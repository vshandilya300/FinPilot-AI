package com.finpilot.ai.service;

import com.finpilot.ai.analytics.AnalyticsToolResult;
import com.finpilot.ai.knowledge.RetrievedKnowledgeChunk;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class ChatClientAiProviderTest {
    @Test
    void sendsRagEvidenceAndQuestionThroughSharedChatClient() {
        ChatClient chatClient = mock(ChatClient.class);
        ChatClient.ChatClientRequestSpec prompt = mock(ChatClient.ChatClientRequestSpec.class);
        ChatClient.CallResponseSpec call = mock(ChatClient.CallResponseSpec.class);
        when(chatClient.prompt()).thenReturn(prompt);
        when(prompt.system(anyString())).thenReturn(prompt);
        when(prompt.user(anyString())).thenReturn(prompt);
        when(prompt.call()).thenReturn(call);
        when(call.content()).thenReturn("Save a small amount regularly [S1].");
        var evidence = new RetrievedKnowledgeChunk(UUID.randomUUID(), UUID.randomUUID(), "Emergency savings",
                "https://example.test/emergency-savings", 0, "Build savings gradually.", 0.8);

        var provider = new ChatClientAiProvider(chatClient);
        String answer = provider.complete("How do I start an emergency fund?", List.of(evidence));

        assertThat(answer).isEqualTo("Save a small amount regularly [S1].");
        verify(prompt).system(contains("Answer only from the supplied retrieved evidence"));
        verify(prompt).user(contains("[S1] title: Emergency savings"));
        verify(prompt).user(contains("How do I start an emergency fund?"));
    }

    @Test
    void analyticsPromptReceivesOnlyTrustedBackendFactsAndKeepsAnswer() {
        ChatClient chatClient = mock(ChatClient.class);
        ChatClient.ChatClientRequestSpec prompt = mock(ChatClient.ChatClientRequestSpec.class);
        ChatClient.CallResponseSpec call = mock(ChatClient.CallResponseSpec.class);
        when(chatClient.prompt()).thenReturn(prompt);
        when(prompt.system(anyString())).thenReturn(prompt);
        when(prompt.user(anyString())).thenReturn(prompt);
        when(prompt.call()).thenReturn(call);
        when(call.content()).thenReturn("Your available amount is 125.00 USD.");

        var provider = new ChatClientAiProvider(chatClient);
        var trusted = new AnalyticsToolResult("walletBalance", "current", "USD", "available balance 125.00 USD");
        String answer = provider.explainAnalytics("What is my balance?", trusted);

        assertThat(answer).contains("125.00 USD");
        verify(prompt).user(contains("available balance 125.00 USD"));
        verify(prompt).user(contains("What is my balance?"));
        verify(prompt).system(contains("trusted numeric results"));
    }
}
