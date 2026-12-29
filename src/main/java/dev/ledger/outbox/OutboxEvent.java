package dev.ledger.outbox;

import java.util.UUID;

public record OutboxEvent (UUID id, UUID transferId, String payload){
}
