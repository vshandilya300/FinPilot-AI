package com.finpilot.wallet.dto;

import jakarta.validation.constraints.Positive;

public record GoalAmountRequest(@Positive long amountMinor) {
}
