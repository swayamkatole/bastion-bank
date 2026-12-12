package dev.bastion.ledger;

import java.util.UUID;

public record Account(UUID id, UUID ownerId, String kind, long balancePaise) {}
