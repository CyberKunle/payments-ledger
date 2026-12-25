package dev.ledger.account;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateAccountRequest(
        @NotBlank @Size(max=100) String ownerName,
        @Pattern(regexp = "[A-Z]{3}") @NotBlank String currency
) {}
