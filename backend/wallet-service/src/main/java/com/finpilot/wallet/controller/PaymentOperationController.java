package com.finpilot.wallet.controller;

import com.finpilot.wallet.dto.FundingRequest;
import com.finpilot.wallet.dto.PaymentOperationResponse;
import com.finpilot.wallet.dto.WalletFundsResponse;
import com.finpilot.wallet.service.PaymentOperationService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@SecurityRequirement(name = "bearerAuth")
public class PaymentOperationController {
    private final PaymentOperationService service;
    public PaymentOperationController(PaymentOperationService service) { this.service = service; }

    @PostMapping("/funding-requests")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public PaymentOperationResponse fund(@AuthenticationPrincipal Jwt jwt,
            @RequestHeader(value = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody FundingRequest request) {
        return service.requestFunding(UUID.fromString(jwt.getSubject()), request, key);
    }

    @GetMapping("/funding-requests/{id}")
    public PaymentOperationResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return service.getOwned(UUID.fromString(jwt.getSubject()), id);
    }

    @PostMapping("/withdrawal-requests")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public PaymentOperationResponse withdraw(@AuthenticationPrincipal Jwt jwt,
            @RequestHeader(value = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody FundingRequest request) {
        return service.requestWithdrawal(UUID.fromString(jwt.getSubject()), request, key);
    }

    @GetMapping("/payment-operations/{id}")
    public PaymentOperationResponse getOperation(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return service.getOwned(UUID.fromString(jwt.getSubject()), id);
    }

    @GetMapping("/wallet-funds")
    public WalletFundsResponse walletFunds(@AuthenticationPrincipal Jwt jwt) {
        return service.walletFunds(UUID.fromString(jwt.getSubject()));
    }

    @PostMapping("/withdrawal-requests/{id}/cancel")
    public PaymentOperationResponse cancel(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return service.cancelWithdrawal(UUID.fromString(jwt.getSubject()), id);
    }
}
