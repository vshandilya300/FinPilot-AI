package com.finpilot.wallet.controller;

import com.finpilot.wallet.dto.CreateTransferRequest;
import com.finpilot.wallet.dto.TransferHistoryResponse;
import com.finpilot.wallet.dto.TransferResponse;
import com.finpilot.wallet.service.TransferService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;
import java.util.List;

@RestController
@RequestMapping("/api/transfers")
@SecurityRequirement(name = "bearerAuth")
public class TransferController {

    private final TransferService transferService;

    public TransferController(TransferService transferService) {
        this.transferService = transferService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TransferResponse transfer(@AuthenticationPrincipal Jwt jwt,
                                     @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
                                     @Valid @RequestBody CreateTransferRequest request) {
        return transferService.transfer(UUID.fromString(jwt.getSubject()), request, idempotencyKey);
    }

    @GetMapping
    public List<TransferHistoryResponse> recentHistory(@AuthenticationPrincipal Jwt jwt) {
        return transferService.recentHistory(UUID.fromString(jwt.getSubject()));
    }
}
