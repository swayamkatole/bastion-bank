package dev.bastion.ledger;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.*;

@RestController
public class EntryController {
    public record Entry(long id, UUID transferId, long amountPaise, Instant createdAt) {}
    public record Page(List<Entry> items, Long nextCursor) {}

    private final AccountRepository accounts;
    private final JdbcClient jdbc;

    public EntryController(AccountRepository accounts, JdbcClient jdbc) {
        this.accounts = accounts;
        this.jdbc = jdbc;
    }

    @GetMapping("/accounts/{id}/entries")
    public Page entries(@PathVariable UUID id,
                        @RequestParam(defaultValue = "20") int limit,
                        @RequestParam(defaultValue = "0") long after) {
        if (accounts.findById(id).isEmpty()) {
            throw new AccountNotFoundException("Account not found");
        }
        int size = Math.max(1, Math.min(limit, 100));
        List<Entry> rows = jdbc.sql("""
                SELECT id, transfer_id, amount_paise, created_at FROM ledger_entries
                WHERE account_id = :account AND id > :after ORDER BY id LIMIT :limit""")
            .param("account", id).param("after", after).param("limit", size + 1)
            .query((rs, n) -> new Entry(rs.getLong("id"), rs.getObject("transfer_id", UUID.class),
                    rs.getLong("amount_paise"), rs.getTimestamp("created_at").toInstant()))
            .list();
        boolean more = rows.size() > size;
        List<Entry> items = more ? rows.subList(0, size) : rows;
        return new Page(items, more ? items.get(size - 1).id() : null);
    }
}
