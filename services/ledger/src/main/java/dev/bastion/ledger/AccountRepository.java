package dev.bastion.ledger;

import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class AccountRepository {
    private final JdbcClient jdbc;

    public AccountRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Account create(UUID ownerId) {
        UUID id = UUID.randomUUID();
        jdbc.sql("INSERT INTO accounts (id, owner_id, kind) VALUES (:id, :owner, 'CUSTOMER')")
                .param("id", id)
                .param("owner", ownerId)
                .update();
        return new Account(id, ownerId, "CUSTOMER", 0);
    }

    public Optional<Account> findById(UUID id) {
        return jdbc.sql("SELECT id, owner_id, kind, balance_paise FROM accounts WHERE id = :id")
                .param("id", id)
                .query(Account.class)
                .optional();
    }

    public Optional<Account> lockForUpdate(UUID id) {
        return jdbc.sql("SELECT id, owner_id, kind, balance_paise FROM accounts WHERE id = :id FOR NO KEY UPDATE")
                .param("id", id)
                .query(Account.class)
                .optional();
    }

    public void applyDelta(UUID id, long deltaPaise) {
        jdbc.sql("UPDATE accounts SET balance_paise = balance_paise + :delta, version = version + 1 WHERE id = :id")
                .param("delta", deltaPaise)
                .param("id", id)
                .update();
    }
}