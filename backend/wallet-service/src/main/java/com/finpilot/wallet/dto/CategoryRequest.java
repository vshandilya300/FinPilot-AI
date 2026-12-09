package com.finpilot.wallet.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CategoryRequest(
        @NotBlank @Size(max = 80) String name,
        @Pattern(regexp = "^#[0-9A-Fa-f]{6}$") String color,
        @NotBlank @Pattern(regexp = "^(EXPENSE|INCOME)$") String kind) { }
