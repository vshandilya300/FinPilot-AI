package com.finpilot.ai.service;

import com.finpilot.ai.analytics.AnalyticsIntent;
import com.finpilot.ai.analytics.AnalyticsIntentRouter;
import com.finpilot.ai.analytics.AnalyticsToolResult;
import com.finpilot.ai.analytics.WalletAnalyticsClient;
import com.finpilot.ai.dto.KnowledgeCitation;
import com.finpilot.ai.knowledge.KnowledgeRetrievalService;
import com.finpilot.ai.knowledge.RetrievedKnowledgeChunk;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AiChatServiceRoutingTest {
    private ObjectProvider<AiChatProvider> providerBean;
    private AiChatProvider provider;
    private KnowledgeRetrievalService retrieval;
    private WalletAnalyticsClient walletAnalytics;
    private AiChatService service;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        providerBean = mock(ObjectProvider.class);
        provider = mock(AiChatProvider.class);
        retrieval = mock(KnowledgeRetrievalService.class);
        walletAnalytics = mock(WalletAnalyticsClient.class);
        when(providerBean.getIfAvailable()).thenReturn(provider);
        service = new AiChatService(providerBean, retrieval, new AnalyticsIntentRouter(), walletAnalytics, mock(AiRequestObserver.class));
    }

    @Test
    void sendsOnlyAuthenticatedTokenToWalletToolAndReturnsToolRoute() {
        String question = "How much did I spend last month?";
        AnalyticsToolResult result = new AnalyticsToolResult("monthlySpend", "2026-11", "USD", "categorized expense total 42.00 USD");
        when(walletAnalytics.execute(AnalyticsIntent.MONTHLY_SPEND, YearMonth.now(java.time.ZoneOffset.UTC).minusMonths(1), "signed-user-token"))
                .thenReturn(result);
        when(provider.explainAnalytics(question, result)).thenReturn("Your categorized spending was $42.00.");

        var response = service.chat(question, "signed-user-token");

        assertThat(response.answer()).contains("$42.00");
        assertThat(response.route()).isEqualTo("MONTHLY_SPEND");
        verify(walletAnalytics).execute(eq(AnalyticsIntent.MONTHLY_SPEND), any(YearMonth.class), eq("signed-user-token"));
        verifyNoInteractions(retrieval);
        verify(provider).explainAnalytics(question, result);
    }

    @Test
    void explainsAuthenticatedWalletBalanceFromTrustedBackendValue() {
        String question = "What is my current balance?";
        AnalyticsToolResult result = new AnalyticsToolResult("walletBalance", "current", "USD", "Current wallet balance 125.00 USD.");
        when(walletAnalytics.execute(AnalyticsIntent.WALLET_BALANCE, YearMonth.now(java.time.ZoneOffset.UTC), "signed-user-token"))
                .thenReturn(result);
        when(provider.explainAnalytics(question, result)).thenReturn("Your current balance is $125.00.");

        var response = service.chat(question, "signed-user-token");

        assertThat(response.answer()).contains("125.00");
        assertThat(response.route()).isEqualTo("WALLET_BALANCE");
        verify(walletAnalytics).execute(AnalyticsIntent.WALLET_BALANCE, YearMonth.now(java.time.ZoneOffset.UTC), "signed-user-token");
        verifyNoInteractions(retrieval);
    }

    @Test
    void explainsBudgetSummaryFromTrustedBackendValues() {
        String question = "Am I on track with my budgets this month?";
        AnalyticsToolResult result = new AnalyticsToolResult("budgetSummary", YearMonth.now(java.time.ZoneOffset.UTC).toString(),
                "USD", "Food: limit 200.00 USD, spent 45.00 USD, remaining 155.00 USD.");
        when(walletAnalytics.execute(AnalyticsIntent.BUDGET_SUMMARY, YearMonth.now(java.time.ZoneOffset.UTC), "signed-user-token"))
                .thenReturn(result);
        when(provider.explainAnalytics(question, result)).thenReturn("Food has $155.00 remaining.");

        var response = service.chat(question, "signed-user-token");

        assertThat(response.answer()).contains("155.00");
        assertThat(response.route()).isEqualTo("BUDGET_SUMMARY");
        verify(walletAnalytics).execute(AnalyticsIntent.BUDGET_SUMMARY, YearMonth.now(java.time.ZoneOffset.UTC), "signed-user-token");
        verifyNoInteractions(retrieval);
    }

    @Test
    void ragResponseExposesOnlyCitationsUsedByTheAnswer() {
        String question = "How does compound interest work?";
        var chunk = new RetrievedKnowledgeChunk(UUID.randomUUID(), UUID.randomUUID(), "Compound interest",
                "https://www.investor.gov/compound-interest", 0, "Interest can earn interest over time.", 0.79);
        when(retrieval.retrieve(question)).thenReturn(List.of(chunk));
        when(provider.complete(question, List.of(chunk))).thenReturn("Returns can compound over time [S1].");

        var response = service.chat(question, "signed-user-token");

        assertThat(response.route()).isEqualTo("RAG");
        assertThat(response.citations()).containsExactly(new KnowledgeCitation("S1", chunk.documentId(), chunk.chunkId(),
                chunk.title(), chunk.sourceUrl(), chunk.chunkIndex()));
        verifyNoInteractions(walletAnalytics);
    }

    @Test
    void abstainsWhenRetrievalReturnsNoEvidence() {
        when(retrieval.retrieve(anyString())).thenReturn(List.of());
        var response = service.chat("What is today's exact interest rate at my bank?", "signed-user-token");
        assertThat(response.route()).isEqualTo("ABSTAINED");
        assertThat(response.citations()).isEmpty();
        verifyNoInteractions(walletAnalytics, provider);
    }
}
