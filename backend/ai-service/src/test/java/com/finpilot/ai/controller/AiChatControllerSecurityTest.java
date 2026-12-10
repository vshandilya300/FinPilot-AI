package com.finpilot.ai.controller;

import com.finpilot.ai.config.RequestIdFilter;
import com.finpilot.ai.config.SecurityConfiguration;
import com.finpilot.ai.dto.ChatResponse;
import com.finpilot.ai.service.AiChatService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;

import java.util.List;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AiChatController.class)
@Import({SecurityConfiguration.class, ApiExceptionHandler.class, RequestIdFilter.class, AiChatControllerSecurityTest.TestSecurityEnablement.class})
@TestPropertySource(properties = {
        "app.jwt.secret=FinPilotTestSecretMustBeAtLeastThirtyTwoBytes!",
        "app.jwt.issuer=finpilot-identity"
})
class AiChatControllerSecurityTest {
    @TestConfiguration(proxyBeanMethods = false)
    @EnableWebSecurity
    static class TestSecurityEnablement { }

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private AiChatService aiChatService;

    @Test
    void rejectsAnonymousChatRequestsAndReturnsCorrelationId() throws Exception {
        mvc.perform(post("/api/ai/chat").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"How does compound interest work?\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().exists(RequestIdFilter.HEADER));

        verifyNoInteractions(aiChatService);
    }

    @Test
    void forwardsOnlyVerifiedJwtToTheChatService() throws Exception {
        ChatResponse response = new ChatResponse("Use compounding as an educational concept [S1].",
                "Informational only; not financial, investment, tax, or legal advice.", List.of(), "RAG");
        when(aiChatService.chat("How does compound interest work?", "verified-caller-token")).thenReturn(response);

        mvc.perform(post("/api/ai/chat")
                        .with(jwt().jwt(token -> token.subject("00000000-0000-4000-8000-000000000001")
                                .tokenValue("verified-caller-token")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"How does compound interest work?\",\"userId\":\"00000000-0000-4000-8000-000000000099\"}"))
                .andExpect(status().isOk())
                .andExpect(header().exists(RequestIdFilter.HEADER))
                .andExpect(jsonPath("$.route").value("RAG"));

        verify(aiChatService).chat("How does compound interest work?", "verified-caller-token");
    }
}
