package dev.bastion.ledger;

import java.time.Instant;
import java.util.UUID;

public record TransferResult(UUID transferId, UUID from, UUID to, long amountPaise,
                             Instant createdAt, boolean replayed) {}
