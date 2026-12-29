package dev.ledger.transfer;

import java.time.Instant;
import java.util.UUID;

public record TransferCompleted (
        UUID eventId,
        UUID transferId,
        long amountMinor,
        String currency,
        Instant completedAt
) {
}
