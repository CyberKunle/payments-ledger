package dev.ledger.transfer;

import java.util.UUID;

public record LockedAccount(
        UUID id,
        String currency,
        long balanceMinor,
        boolean isSystem
){}
