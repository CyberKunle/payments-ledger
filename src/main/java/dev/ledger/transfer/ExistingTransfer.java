package dev.ledger.transfer;

import java.util.UUID;

public record ExistingTransfer(UUID id, String requestHash) {
}
