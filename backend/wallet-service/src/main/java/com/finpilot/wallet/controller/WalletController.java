package com.finpilot.wallet.controller;

import com.finpilot.wallet.dto.CreateWalletRequest;
import com.finpilot.wallet.dto.WalletResponse;
import com.finpilot.wallet.service.WalletService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/wallet")
@SecurityRequirement(name = "bearerAuth")
public class WalletController {

    private final WalletService walletService;

    public WalletController(WalletService walletService) {
        this.walletService = walletService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public WalletResponse createWallet(@AuthenticationPrincipal Jwt jwt,
                                       @Valid @RequestBody CreateWalletRequest request) {
        return walletService.createWallet(authenticatedUserId(jwt), request);
    }

    @GetMapping
    public WalletResponse getWallet(@AuthenticationPrincipal Jwt jwt) {
        return walletService.getWallet(authenticatedUserId(jwt));
    }

    private static UUID authenticatedUserId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
