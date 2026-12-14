package dev.bastion.ledger;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.DriverManager;
import org.junit.jupiter.api.Test;

class AppRoleTest extends AbstractPostgresTest {
    @Test
    void appUserCannotRewriteHistory() throws Exception {
        try (var connection = DriverManager.getConnection(POSTGRES.getJdbcUrl(), "ledger_app", "ledger_app_local");
             var statement = connection.createStatement()) {
            for (String sql : new String[] {
                    "UPDATE ledger_entries SET amount_paise = 1",
                    "DELETE FROM ledger_entries",
                    "TRUNCATE ledger_entries",
                    "UPDATE accounts SET owner_id = id"}) {
                assertThatThrownBy(() -> statement.execute(sql)).hasMessageContaining("permission denied");
            }
            assertThatThrownBy(() -> statement.execute("DROP TABLE ledger_entries"))
                    .hasMessageContaining("must be owner");
        }
    }
}
