package com.finpilot.wallet.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public record NotificationPreferenceRequest(
        @NotNull Boolean enabled,
        @DecimalMin("0.01") @DecimalMax("99999999999999999.99") BigDecimal transferThreshold) { }
