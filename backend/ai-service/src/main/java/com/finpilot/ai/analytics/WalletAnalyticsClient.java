package com.finpilot.ai.analytics;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

@Component
public class WalletAnalyticsClient {
    private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ISO_INSTANT;

    private final RestClient restClient;

    public WalletAnalyticsClient(RestClient.Builder restClientBuilder,
                                 @Value("${app.wallet.base-url}") String baseUrl) {
        this.restClient = restClientBuilder.baseUrl(baseUrl).build();
    }

    public AnalyticsToolResult execute(AnalyticsIntent intent, YearMonth month, String accessToken) {
        try {
            return switch (intent) {
                case MONTHLY_SPEND -> monthlySpend(month, accessToken);
                case CATEGORY_SUMMARY -> categorySummary(month, accessToken);
                case RECENT_TRANSFERS -> recentTransfers(accessToken);
                case WALLET_BALANCE -> walletBalance(month, accessToken);
                case BUDGET_SUMMARY -> budgetSummary(month, accessToken);
            };
        } catch (RestClientException exception) {
            throw new WalletAnalyticsException(exception);
        }
    }

    private AnalyticsToolResult monthlySpend(YearMonth month, String token) {
        Instant from = month.atDay(1).atStartOfDay().toInstant(ZoneOffset.UTC);
        Instant to = month.plusMonths(1).atDay(1).atStartOfDay().toInstant(ZoneOffset.UTC);
        SummaryResponse summary = restClient.get()
                .uri(uri -> uri.path("/api/v1/analytics/summary").queryParam("from", from).queryParam("to", to).build())
                .headers(headers -> headers.setBearerAuth(token))
                .retrieve().body(SummaryResponse.class);
        if (summary == null) throw new RestClientException("Wallet analytics returned an empty summary");
        return new AnalyticsToolResult("monthlySpend", month.toString(), summary.currency(),
                "Completed outgoing transfers assigned an EXPENSE category total " + amount(summary.categorizedSpending())
                        + " " + summary.currency() + ". This excludes uncategorized transfers, incoming transfers, and withdrawals.");
    }

    private AnalyticsToolResult walletBalance(YearMonth month, String token) {
        Instant from = month.atDay(1).atStartOfDay().toInstant(ZoneOffset.UTC);
        Instant to = month.plusMonths(1).atDay(1).atStartOfDay().toInstant(ZoneOffset.UTC);
        SummaryResponse summary = restClient.get()
                .uri(uri -> uri.path("/api/v1/analytics/summary").queryParam("from", from).queryParam("to", to).build())
                .headers(headers -> headers.setBearerAuth(token))
                .retrieve().body(SummaryResponse.class);
        if (summary == null) throw new RestClientException("Wallet analytics returned an empty balance summary");
        return new AnalyticsToolResult("walletBalance", "current", summary.currency(),
                "Current wallet balance " + amount(summary.currentBalance()) + " " + summary.currency() + ".");
    }

    private AnalyticsToolResult budgetSummary(YearMonth month, String token) {
        List<Budget> budgets = restClient.get()
                .uri(uri -> uri.path("/api/v1/budgets").queryParam("month", month.toString()).build())
                .headers(headers -> headers.setBearerAuth(token))
                .retrieve().body(new org.springframework.core.ParameterizedTypeReference<>() { });
        if (budgets == null) throw new RestClientException("Wallet analytics returned an empty budget summary");
        List<Budget> shown = budgets.stream().limit(8).toList();
        String facts = shown.isEmpty() ? "No budgets are set for this period."
                : shown.stream().map(budget -> budget.categoryName() + ": limit " + amount(budget.amountLimit())
                        + " " + budget.currency() + ", spent " + amount(budget.spent()) + " " + budget.currency()
                        + ", remaining " + amount(budget.remaining()) + " " + budget.currency()
                        + ", status " + budget.status())
                .collect(Collectors.joining("\n"));
        String currency = shown.isEmpty() ? "none" : shown.getFirst().currency();
        return new AnalyticsToolResult("budgetSummary", month.toString(), currency,
                "Read-only budget totals for " + month + ":\n" + facts
                        + "\nValues are taken from the authenticated wallet service; no amounts are estimated by the language model.");
    }

    private AnalyticsToolResult categorySummary(YearMonth month, String token) {
        CategoryResponse response = restClient.get()
                .uri(uri -> uri.path("/api/v1/categories").queryParam("month", month.toString()).build())
                .headers(headers -> headers.setBearerAuth(token))
                .retrieve().body(CategoryResponse.class);
        if (response == null) throw new RestClientException("Wallet analytics returned an empty category summary");
        List<Category> expenses = response.categories() == null ? List.of() : response.categories().stream()
                .filter(category -> "EXPENSE".equals(category.kind()))
                .limit(8)
                .toList();
        String facts = expenses.isEmpty() ? "No categorized expenses are recorded for this period."
                : expenses.stream().map(category -> category.name() + ": " + amount(category.spending()) + " " + response.currency())
                .collect(Collectors.joining("\n"));
        return new AnalyticsToolResult("categorySummary", month.toString(), response.currency(),
                "Categorized outgoing expenses for " + month + ":\n" + facts
                        + "\nOnly completed outgoing transfers assigned an EXPENSE category are included; uncategorized activity is excluded.");
    }

    private AnalyticsToolResult recentTransfers(String token) {
        TransactionPageResponse page = restClient.get()
                .uri(uri -> uri.path("/api/v1/transactions").queryParam("limit", 5).queryParam("sort", "NEWEST").build())
                .headers(headers -> headers.setBearerAuth(token))
                .retrieve().body(TransactionPageResponse.class);
        if (page == null) throw new RestClientException("Wallet analytics returned an empty transaction summary");
        List<Transaction> items = page.items() == null ? List.of() : page.items();
        String facts = items.isEmpty() ? "No recent transfers are recorded."
                : items.stream().map(item -> item.direction() + " " + amount(item.amount()) + " " + item.currency()
                                + ", status " + item.status() + ", at " + (item.createdAt() == null ? "unknown time" : TIMESTAMP.format(item.createdAt()))
                                + (item.categoryName() == null ? "" : ", category " + item.categoryName()))
                        .collect(Collectors.joining("\n"));
        String currency = items.isEmpty() ? "none" : items.getFirst().currency();
        return new AnalyticsToolResult("recentTransfers", "latest " + items.size() + " transactions", currency,
                facts + "\nOnly the five most recent wallet transactions are provided; counterparty names, wallet IDs, and transaction IDs are omitted.");
    }

    private String amount(BigDecimal value) {
        return Objects.requireNonNullElse(value, BigDecimal.ZERO).setScale(2).toPlainString();
    }

    private record SummaryResponse(String currency, BigDecimal currentBalance, BigDecimal categorizedSpending) { }
    private record CategoryResponse(String currency, List<Category> categories) { }
    private record Category(String name, String kind, BigDecimal spending) { }
    private record TransactionPageResponse(List<Transaction> items) { }
    private record Transaction(String direction, BigDecimal amount, String currency, String status,
                               Instant createdAt, String categoryName) { }
    private record Budget(String categoryName, BigDecimal amountLimit, BigDecimal spent, BigDecimal remaining,
                          BigDecimal percentUsed, String currency, String status) { }
}
