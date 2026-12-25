package dev.ledger.account;

import java.time.Instant;
import java.util.UUID;

public record AccountResponse(UUID id, String ownerName, String currency, long balanceMinor, Instant createdAt){
    static AccountResponse from(Account account){
        return new AccountResponse(account.getId(),
                account.getOwnerName(), account.getCurrency(), account.getBalanceMinor(), account.getCreatedAt());
        }
}
