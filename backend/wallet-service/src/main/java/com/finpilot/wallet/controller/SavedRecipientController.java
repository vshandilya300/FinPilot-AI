package com.finpilot.wallet.controller;

import com.finpilot.wallet.dto.SavedRecipientRequest;
import com.finpilot.wallet.dto.SavedRecipientResponse;
import com.finpilot.wallet.service.SavedRecipientService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/recipients")
@SecurityRequirement(name = "bearerAuth")
public class SavedRecipientController {
    private final SavedRecipientService service;
    public SavedRecipientController(SavedRecipientService service) { this.service = service; }

    @GetMapping
    public List<SavedRecipientResponse> list(@AuthenticationPrincipal Jwt jwt) {
        return service.list(UUID.fromString(jwt.getSubject()));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SavedRecipientResponse save(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody SavedRecipientRequest request) {
        return service.save(UUID.fromString(jwt.getSubject()), request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        service.remove(UUID.fromString(jwt.getSubject()), id);
    }
}
