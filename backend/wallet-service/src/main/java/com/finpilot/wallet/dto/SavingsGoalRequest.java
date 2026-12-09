package com.finpilot.wallet.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.FutureOrPresent;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record SavingsGoalRequest(@NotBlank @Size(max = 80) String name,
                                 @Positive long targetMinor,
                                 @NotNull @Pattern(regexp = "^[A-Z]{3}$") String currency,
                                 @FutureOrPresent LocalDate targetDate) {
    public SavingsGoalRequest(String name, long targetMinor, String currency) {
        this(name, targetMinor, currency, null);
    }
}
