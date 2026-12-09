package com.finpilot.wallet.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.util.UUID;

public record BudgetRequest(
        @NotNull UUID categoryId,
        @NotBlank String month,
        @NotNull @DecimalMin("0.01") @DecimalMax("99999999999999999.99") BigDecimal amountLimit) { }
