package dev.ledger.transfer;

import java.time.Instant;
import java.util.UUID;

public record TransferDetails (UUID id, UUID fromAccountId, UUID toAccountId,
                               long amountMinor, String currency, Instant createdAt){
}
