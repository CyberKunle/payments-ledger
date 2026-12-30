package dev.ledger.transfer;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

import java.util.UUID;

public record CreateTransferRequest (
        @NotNull UUID fromAccountId,
        @NotNull UUID toAccountId,
        @Positive @Max(1_000_000_000) long amountMinor,
        @Pattern(regexp = "[A-Z]{3}") @NotBlank String currency
){}
