package dev.bastion.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

class TransferServiceTest extends AbstractPostgresTest {
    static final UUID TREASURY = UUID.fromString("00000000-0000-0000-0000-000000000001");

    @Autowired TransferService service;
    @Autowired JdbcClient jdbc;
    @Autowired TransactionTemplate tx;

    @Test
    void transferMovesMoneyAndWritesBalancedEntries() {
        UUID a = account(), b = account();
        fund(a, 1000);
        var result = send(key(), a, b, 400);
        assertThat(balance(a)).isEqualTo(600);
        assertThat(balance(b)).isEqualTo(400);
        assertThat(count("SELECT count(*) FROM ledger_entries WHERE transfer_id = ?", result.transferId())).isEqualTo(2);
        assertThat(count("SELECT sum(amount_paise) FROM ledger_entries WHERE transfer_id = ?", result.transferId())).isZero();
    }

    @Test
    void insufficientFundsRejectedAndNothingChanges() {
        UUID a = account(), b = account();
        fund(a, 100);
        String key = key();
        assertThatThrownBy(() -> send(key, a, b, 101)).isInstanceOf(InsufficientFundsException.class);
        assertThat(balance(a)).isEqualTo(100);
        assertThat(balance(b)).isZero();
        assertThat(count("SELECT count(*) FROM transfers WHERE idempotency_key = ?", key)).isZero();
        assertThat(count("SELECT count(*) FROM ledger_entries WHERE account_id = ?", b)).isZero();
    }

    @Test
    void databaseRejectsOverdraftEvenIfCodeIsBypassed() {
        UUID a = account();
        assertThatThrownBy(() -> jdbc.sql("UPDATE accounts SET balance_paise = -1 WHERE id = ?").param(a).update())
                .hasStackTraceContaining("no_customer_overdraft");
    }

    @Test
    void databaseRejectsUnbalancedEntries() {
        UUID a = account();
        assertThatThrownBy(() -> tx.executeWithoutResult(s -> entry(rawTransfer(a), a, 100)))
                .hasStackTraceContaining("unbalanced");
    }

    @Test
    void ledgerIsAppendOnly() {
        UUID a = account();
        tx.executeWithoutResult(s -> {
            UUID id = rawTransfer(a);
            entry(id, TREASURY, -100);
            entry(id, a, 100);
            jdbc.sql("UPDATE accounts SET balance_paise = balance_paise - 100 WHERE id = ?").param(TREASURY).update();
            jdbc.sql("UPDATE accounts SET balance_paise = balance_paise + 100 WHERE id = ?").param(a).update();
        });
        for (String sql : new String[] {"UPDATE ledger_entries SET amount_paise = 1",
                "DELETE FROM ledger_entries", "TRUNCATE ledger_entries"}) {
            assertThatThrownBy(() -> jdbc.sql(sql).update()).hasStackTraceContaining("append-only");
        }
    }

    @Test
    void sameKeySameRequestIsReplayedNotDuplicated() {
        UUID a = account(), b = account();
        fund(a, 1000);
        String key = key();
        var first = send(key, a, b, 100);
        var second = send(key, a, b, 100);
        assertThat(first.replayed()).isFalse();
        assertThat(second.replayed()).isTrue();
        assertThat(second.transferId()).isEqualTo(first.transferId());
        assertThat(balance(a)).isEqualTo(900);
    }

    @Test
    void sameKeyDifferentRequestIsConflict() {
        UUID a = account(), b = account();
        fund(a, 1000);
        String key = key();
        send(key, a, b, 100);
        assertThatThrownBy(() -> send(key, a, b, 200)).isInstanceOf(IdempotencyConflictException.class);
    }

    @Test
    void concurrentTransfersNeverOverdraw() throws Exception {
        UUID a = account(), b = account();
        fund(a, 3000);
        assertThat(race(50, i -> send(key(), a, b, 100))).isEqualTo(30);
        assertThat(balance(a)).isZero();
        assertThat(balance(b)).isEqualTo(3000);
    }

    @Test
    void oppositeTransfersNeverDeadlock() throws Exception {
        UUID a = account(), b = account();
        fund(a, 10000);
        fund(b, 10000);
        assertThat(race(100, i -> send(key(), i % 2 == 0 ? a : b, i % 2 == 0 ? b : a, 100))).isEqualTo(100);
        assertThat(balance(a)).isEqualTo(10000);
        assertThat(balance(b)).isEqualTo(10000);
    }

    @Test
    void concurrentSameKeyCreatesOneTransfer() throws Exception {
        UUID a = account(), b = account();
        fund(a, 1000);
        String key = key();
        assertThat(race(10, i -> send(key, a, b, 100))).isEqualTo(10);
        assertThat(count("SELECT count(*) FROM transfers WHERE idempotency_key = ?", key)).isEqualTo(1);
        assertThat(balance(a)).isEqualTo(900);
    }

    // starts n threads at the same moment, returns how many succeeded
    int race(int n, java.util.function.IntConsumer task) throws Exception {
        var pool = java.util.concurrent.Executors.newFixedThreadPool(n);
        var start = new java.util.concurrent.CountDownLatch(1);
        var results = new java.util.ArrayList<java.util.concurrent.Future<Boolean>>();
        for (int i = 0; i < n; i++) {
            int number = i;
            results.add(pool.submit(() -> {
                start.await();
                try {
                    task.accept(number);
                    return true;
                } catch (InsufficientFundsException e) {
                    return false;
                }
            }));
        }
        start.countDown();
        int succeeded = 0;
        try {
            for (var r : results) {
                if (r.get(60, java.util.concurrent.TimeUnit.SECONDS)) succeeded++;
            }
        } finally {
            pool.shutdownNow();
        }
        return succeeded;
    }

    @Test
    void balancesReconcileWithEntries() {
        UUID a = account(), b = account();
        fund(a, 500);
        send(key(), a, b, 200);
        assertThat(count("""
                SELECT count(*) FROM accounts x WHERE x.balance_paise <>
                  (SELECT coalesce(sum(amount_paise), 0) FROM ledger_entries e WHERE e.account_id = x.id)
                """)).isZero();
        assertThat(count("SELECT sum(balance_paise) FROM accounts")).isZero();
    }

    UUID account() {
        UUID id = UUID.randomUUID();
        jdbc.sql("INSERT INTO accounts (id, owner_id, kind) VALUES (?, ?, 'CUSTOMER')")
                .param(id).param(UUID.randomUUID()).update();
        return id;
    }

    UUID rawTransfer(UUID to) {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO transfers (id, idempotency_key, request_hash, from_account_id, to_account_id, amount_paise)
                VALUES (?, ?, 'test', ?, ?, 100)""")
                .param(id).param(key()).param(TREASURY).param(to).update();
        return id;
    }

    void entry(UUID transfer, UUID account, long amount) {
        jdbc.sql("INSERT INTO ledger_entries (transfer_id, account_id, amount_paise) VALUES (?, ?, ?)")
                .param(transfer).param(account).param(amount).update();
    }

    String key() { return UUID.randomUUID().toString(); }

    void fund(UUID account, long amount) { send(key(), TREASURY, account, amount); }

    TransferResult send(String key, UUID from, UUID to, long amount) {
        return service.transfer(key, new TransferRequest(from, to, amount));
    }

    long balance(UUID id) { return count("SELECT balance_paise FROM accounts WHERE id = ?", id); }

    long count(String sql, Object... params) {
        var spec = jdbc.sql(sql);
        for (Object p : params) spec = spec.param(p);
        return spec.query(Long.class).single();
    }
}
