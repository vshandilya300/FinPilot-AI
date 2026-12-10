package com.finpilot.ai.analytics;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.YearMonth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.MediaType.APPLICATION_JSON;

class WalletAnalyticsClientTest {
    @Test
    void readsBalanceFromAuthenticatedWalletAnalyticsEndpoint() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        var client = new WalletAnalyticsClient(builder, "http://wallet.test");
        server.expect(requestTo(org.hamcrest.Matchers.containsString("/api/v1/analytics/summary")))
                .andExpect(method(GET))
                .andExpect(header("Authorization", "Bearer signed-user-token"))
                .andRespond(withSuccess("""
                        {"currency":"USD","currentBalance":125.00,"categorizedSpending":10.00}
                        """, APPLICATION_JSON));

        AnalyticsToolResult result = client.execute(AnalyticsIntent.WALLET_BALANCE, YearMonth.of(2026, 12), "signed-user-token");

        assertThat(result.trustedFacts()).contains("125.00 USD");
        server.verify();
    }

    @Test
    void readsBudgetValuesAsAuthenticatedBackendFacts() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        var client = new WalletAnalyticsClient(builder, "http://wallet.test");
        server.expect(requestTo("http://wallet.test/api/v1/budgets?month=2026-12"))
                .andExpect(method(GET))
                .andExpect(header("Authorization", "Bearer signed-user-token"))
                .andRespond(withSuccess("""
                        [{"categoryName":"Food","amountLimit":200.00,"spent":45.00,"remaining":155.00,"percentUsed":22.5,"currency":"USD","status":"ON_TRACK"}]
                        """, APPLICATION_JSON));

        AnalyticsToolResult result = client.execute(AnalyticsIntent.BUDGET_SUMMARY, YearMonth.of(2026, 12), "signed-user-token");

        assertThat(result.trustedFacts()).contains("limit 200.00 USD", "spent 45.00 USD", "remaining 155.00 USD");
        server.verify();
    }
}
