package dev.bastion.ledger;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TransferService {
    private final AccountRepository accounts;
    private final JdbcClient jdbc;

    public TransferService(AccountRepository accounts, JdbcClient jdbc) {
        this.accounts = accounts;
        this.jdbc = jdbc;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public TransferResult transfer(String idempotencyKey, TransferRequest request) {
        UUID from = request.fromAccountId();
        UUID to = request.toAccountId();
        long amount = request.amountPaise();

        // 1. refuse bad requests
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new MissingIdempotencyKeyException("Idempotency-Key is required");
        }
        if (amount <= 0)
            throw new IllegalArgumentException("Amount must be positive");
        if (from.equals(to))
            throw new IllegalArgumentException("Accounts must be different");

        // 2. record the request; does nothing if this key was already used
        String hash = sha256(from + "|" + to + "|" + amount);
        UUID id = UUID.randomUUID();
        Instant createdAt;
        try {
            createdAt = jdbc
                    .sql("""
                            INSERT INTO transfers (id, idempotency_key, request_hash, from_account_id, to_account_id, amount_paise)
                            VALUES (:id, :key, :hash, :from, :to, :amount)
                            ON CONFLICT (idempotency_key) DO NOTHING
                            RETURNING created_at""")
                    .param("id", id).param("key", idempotencyKey).param("hash", hash)
                    .param("from", from).param("to", to).param("amount", amount)
                    .query((rs, n) -> rs.getTimestamp("created_at").toInstant())
                    .optional().orElse(null);
        } catch (DataIntegrityViolationException e) {
            throw new AccountNotFoundException("Account not found");
        }
        if (createdAt == null)
            return replay(idempotencyKey, hash);

        // 3. lock both accounts, always in the same order (avoids deadlock)
        boolean fromFirst = from.compareTo(to) < 0;
        Account first = lock(fromFirst ? from : to);
        Account second = lock(fromFirst ? to : from);
        Account sender = fromFirst ? first : second;

        // 4. enough money?
        if (sender.kind().equals("CUSTOMER") && sender.balancePaise() < amount) {
            throw new InsufficientFundsException("Insufficient funds");
        }

        // 5. write both entries and update both balances
        addEntry(id, from, -amount);
        addEntry(id, to, amount);
        accounts.applyDelta(from, -amount);
        accounts.applyDelta(to, amount);

        return new TransferResult(id, from, to, amount, createdAt, false);
    }

    private TransferResult replay(String key, String hash) {
        return jdbc.sql("SELECT * FROM transfers WHERE idempotency_key = :key")
                .param("key", key)
                .query((rs, n) -> {
                    if (!rs.getString("request_hash").equals(hash)) {
                        throw new IdempotencyConflictException("Key reused with a different request");
                    }
                    return new TransferResult(
                            rs.getObject("id", UUID.class),
                            rs.getObject("from_account_id", UUID.class),
                            rs.getObject("to_account_id", UUID.class),
                            rs.getLong("amount_paise"),
                            rs.getTimestamp("created_at").toInstant(),
                            true);
                })
                .single();
    }

    private Account lock(UUID id) {
        return accounts.lockForUpdate(id)
                .orElseThrow(() -> new AccountNotFoundException("Account not found"));
    }

    private void addEntry(UUID transferId, UUID accountId, long amount) {
        jdbc.sql("INSERT INTO ledger_entries (transfer_id, account_id, amount_paise) VALUES (:t, :a, :amt)")
            .param("t", transferId).param("a", accountId).param("amt", amount)
            .update();
    }

    private static String sha256(String text) {
        try {
            var md = MessageDigest.getInstance("SHA-256");
            var bytes = text.getBytes(StandardCharsets.UTF_8);
            return HexFormat.of().formatHex(md.digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
