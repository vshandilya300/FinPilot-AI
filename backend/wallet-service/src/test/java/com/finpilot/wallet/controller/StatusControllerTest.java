package com.finpilot.wallet.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import com.finpilot.wallet.config.JwtConfiguration;
import com.finpilot.wallet.config.SecurityConfiguration;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(value = StatusController.class, properties = {
        "app.jwt.secret=test-jwt-secret-that-is-at-least-32-bytes-long",
        "app.jwt.issuer=finpilot-identity"
})
@Import({SecurityConfiguration.class, JwtConfiguration.class})
class StatusControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void returnsServiceStatus() throws Exception {
        mockMvc.perform(get("/api/v1/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.service").value("wallet-service"))
                .andExpect(jsonPath("$.status").value("RUNNING"))
                .andExpect(jsonPath("$.project").value("FinPilot AI"));
    }
}
