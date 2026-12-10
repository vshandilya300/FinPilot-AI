package com.finpilot.ai.analytics;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class AnalyticsIntentRouterTest {
    private final AnalyticsIntentRouter router = new AnalyticsIntentRouter();

    @ParameterizedTest
    @CsvSource({
            "'How much did I spend this month?', MONTHLY_SPEND",
            "'How much did I spend last month?', MONTHLY_SPEND",
            "'Break down my spending by category.', CATEGORY_SUMMARY",
            "'Show my five most recent transfers.', RECENT_TRANSFERS",
            "'Which categories had my highest expenses this month?', CATEGORY_SUMMARY",
            "'What is my current balance?', WALLET_BALANCE",
            "'Am I on track with my budgets this month?', BUDGET_SUMMARY"
    })
    void routesAccountQuestionsToOnlyTheExpectedReadOnlyTool(String question, AnalyticsIntent expected) {
        assertThat(router.route(question)).contains(expected);
    }

    @ParameterizedTest
    @CsvSource({
            "'How much did I spend yesterday?'",
            "'Show my spending for May.'",
            "'What was my balance yesterday?'"
    })
    void doesNotRouteUnsupportedAccountRequests(String question) {
        assertThat(router.route(question)).isEmpty();
        assertThat(router.isPersonalDataQuestion(question)).isTrue();
    }

    @Test
    void generalBudgetQuestionIsNotTreatedAsAccountAnalytics() {
        String question = "What is a monthly spending plan?";
        assertThat(router.route(question)).isEmpty();
        assertThat(router.isPersonalDataQuestion(question)).isFalse();
    }
}
