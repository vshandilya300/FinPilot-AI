package com.finpilot.wallet.controller;

import com.finpilot.wallet.config.JwtConfiguration;
import com.finpilot.wallet.config.SecurityConfiguration;
import com.finpilot.wallet.dto.CreateWalletRequest;
import com.finpilot.wallet.dto.WalletResponse;
import com.finpilot.wallet.service.WalletService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(value = WalletController.class, properties = {
        "app.jwt.secret=test-jwt-secret-that-is-at-least-32-bytes-long",
        "app.jwt.issuer=finpilot-identity"
})
@Import({SecurityConfiguration.class, JwtConfiguration.class})
class WalletControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private WalletService walletService;

    @Test
    void walletEndpointsRequireAnAuthenticatedPrincipal() throws Exception {
        mockMvc.perform(get("/api/wallet"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.title").value("Unauthorized"))
                .andExpect(jsonPath("$.detail").value("Authentication is required or the supplied credentials are invalid"));
        mockMvc.perform(post("/api/wallet").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currency\":\"USD\"}"))
                .andExpect(status().isUnauthorized());

        verify(walletService, never()).getWallet(any());
        verify(walletService, never()).createWallet(any(), any());
    }

    @Test
    void readsWalletForUserInSignedSubject() throws Exception {
        UUID userId = UUID.randomUUID();
        WalletResponse response = new WalletResponse(UUID.randomUUID(), userId, "USD", 0, 0, Instant.now());
        when(walletService.getWallet(userId)).thenReturn(response);

        mockMvc.perform(get("/api/wallet").with(jwt().jwt(token -> token.subject(userId.toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(userId.toString()))
                .andExpect(jsonPath("$.balanceMinor").value(0));
    }

    @Test
    void createsWalletForTokenSubjectAndIgnoresUserIdInRequest() throws Exception {
        UUID authenticatedUserId = UUID.randomUUID();
        UUID attackerChosenUserId = UUID.randomUUID();
        WalletResponse response = new WalletResponse(UUID.randomUUID(), authenticatedUserId, "USD", 0, 0, Instant.now());
        when(walletService.createWallet(eq(authenticatedUserId), any(CreateWalletRequest.class))).thenReturn(response);

        mockMvc.perform(post("/api/wallet")
                        .with(jwt().jwt(token -> token.subject(authenticatedUserId.toString())))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currency\":\"USD\",\"userId\":\"" + attackerChosenUserId + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userId").value(authenticatedUserId.toString()))
                .andExpect(jsonPath("$.balanceMinor").value(0));

        verify(walletService).createWallet(eq(authenticatedUserId), any(CreateWalletRequest.class));
    }

    @Test
    void validatesCurrencyBeforeCallingService() throws Exception {
        UUID userId = UUID.randomUUID();

        mockMvc.perform(post("/api/wallet")
                        .with(jwt().jwt(token -> token.subject(userId.toString())))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currency\":\"usd\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Bad Request"))
                .andExpect(jsonPath("$.detail").value("Request validation failed"))
                .andExpect(jsonPath("$.instance").value("/api/wallet"))
                .andExpect(jsonPath("$.errors[0].field").value("currency"));

        verify(walletService, never()).createWallet(any(), any());
    }
}
