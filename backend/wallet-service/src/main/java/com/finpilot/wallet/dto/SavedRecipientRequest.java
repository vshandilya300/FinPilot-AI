package com.finpilot.wallet.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record SavedRecipientRequest(@NotNull UUID recipientWalletId,
                                    @NotBlank @Size(max = 80) String alias) {
}
