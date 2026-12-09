package com.finpilot.wallet.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Pattern;

public record FundingRequest(@Positive long amountMinor, @NotNull @Pattern(regexp = "^[A-Z]{3}$") String currency) {
}
