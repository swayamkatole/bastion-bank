package dev.bastion.ledger;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class EntryControllerTest extends AbstractPostgresTest {
    @Autowired EntryController controller;
    @Autowired AccountRepository accounts;
    @Autowired TransferService transfers;

    @Test
    void pagesThroughHistoryWithoutGapsOrRepeats() {
        UUID account = accounts.create(UUID.randomUUID()).id();
        UUID treasury = UUID.fromString("00000000-0000-0000-0000-000000000001");
        for (int amount = 1; amount <= 3; amount++) {
            transfers.transfer(UUID.randomUUID().toString(), new TransferRequest(treasury, account, amount));
        }
        var first = controller.entries(account, 2, 0);
        var second = controller.entries(account, 2, first.nextCursor());
        assertThat(first.items()).extracting(EntryController.Entry::amountPaise).containsExactly(1L, 2L);
        assertThat(second.items()).extracting(EntryController.Entry::amountPaise).containsExactly(3L);
        assertThat(second.nextCursor()).isNull();
    }
}
