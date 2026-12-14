package dev.bastion.ledger;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

class IsolationDemoTest extends AbstractPostgresTest {
    @Autowired JdbcClient jdbc;
    @Autowired TransactionTemplate tx;

    @BeforeEach
    void reset() {
        jdbc.sql("DROP TABLE IF EXISTS demo").update();
        jdbc.sql("CREATE TABLE demo (balance BIGINT)").update();
        jdbc.sql("INSERT INTO demo VALUES (1000)").update();
    }

    @Test
    void withoutLocksUpdatesAreLost() throws Exception {
        var everyoneHasRead = new CyclicBarrier(10);
        long left = withdrawTenTimes("SELECT balance FROM demo", everyoneHasRead);
        System.out.println("DEMO without lock: 10 withdrawals of 100 from 1000 left " + left);
        assertThat(left).isEqualTo(900);
    }

    @Test
    void rowLockPreventsLostUpdates() throws Exception {
        long left = withdrawTenTimes("SELECT balance FROM demo FOR UPDATE", null);
        System.out.println("DEMO with FOR UPDATE: 10 withdrawals of 100 from 1000 left " + left);
        assertThat(left).isZero();
    }

    long withdrawTenTimes(String read, CyclicBarrier barrier) throws Exception {
        var pool = Executors.newFixedThreadPool(10);
        var results = new ArrayList<Future<?>>();
        try {
            for (int i = 0; i < 10; i++) {
                results.add(pool.submit(() -> tx.executeWithoutResult(status -> {
                    long balance = jdbc.sql(read).query(Long.class).single();
                    if (barrier != null) {
                        try {
                            barrier.await(20, TimeUnit.SECONDS);
                        } catch (Exception e) {
                            throw new IllegalStateException(e);
                        }
                    }
                    jdbc.sql("UPDATE demo SET balance = ?").param(balance - 100).update();
                })));
            }
            for (var result : results) result.get(30, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }
        return jdbc.sql("SELECT balance FROM demo").query(Long.class).single();
    }
}
