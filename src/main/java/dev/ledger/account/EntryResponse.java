package dev.ledger.account;

import java.time.Instant;
import java.util.UUID;

public record EntryResponse (UUID id, UUID transferId, String direction, long amountMinor,
                             Instant createdAt){
}
