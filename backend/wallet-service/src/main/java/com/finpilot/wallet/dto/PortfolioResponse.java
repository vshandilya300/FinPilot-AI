package com.finpilot.wallet.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class PortfolioResponse {
    private PortfolioResponse() { }

    public record AnalyticsSummary(String currency, BigDecimal currentBalance, BigDecimal sent, BigDecimal received,
                                   BigDecimal funded, BigDecimal withdrawn, BigDecimal netFlow,
                                   long transferCount, BigDecimal categorizedSpending) { }

    public record Cashflow(String currency, String bucket, List<CashflowPoint> points) { }

    public record CashflowPoint(LocalDate date, BigDecimal inflow, BigDecimal outflow,
                                BigDecimal netFlow, BigDecimal balance) { }

    public record BalanceHistory(String currency, String bucket, List<BalancePoint> points) { }
    public record BalancePoint(LocalDate date, BigDecimal balance) { }
    public record TransactionVolume(String currency, String bucket, List<VolumePoint> points) { }
    public record VolumePoint(LocalDate date, long incoming, long outgoing, long funding, long withdrawal) { }

    public record TransactionPage(List<TransactionItem> items, String nextCursor, boolean hasMore,
                                  int limit, String sort) { }

    public record TransactionItem(UUID id, String direction, BigDecimal amount, String currency,
                                  String status, Instant createdAt, String counterpartyLabel,
                                  UUID categoryId, String categoryName, boolean reversed) { }

    public record TransactionDetail(UUID id, String direction, BigDecimal amount, String currency,
                                    String status, Instant createdAt, String counterpartyLabel,
                                    BigDecimal ledgerImpact, UUID categoryId, String categoryName,
                                    UUID reversalTransferId, boolean reversed) { }

    public record Category(UUID id, String name, String kind, String color, boolean system,
                           BigDecimal spending, BigDecimal previousMonthSpending) { }

    public record CategoryBreakdown(String currency, LocalDate month, List<Category> categories) { }

    public record Budget(UUID id, UUID categoryId, String categoryName, String color, LocalDate month,
                         BigDecimal amountLimit, BigDecimal spent, BigDecimal remaining,
                         BigDecimal percentUsed, String currency, String status) { }

    public record Insight(String id, String kind, String title, String message, String severity,
                          BigDecimal amount, String currency) { }

    public record NotificationPreference(boolean enabled, BigDecimal transferThreshold) { }

    public record Notification(UUID id, String title, String message, UUID transferId,
                               Instant createdAt, Instant readAt) { }

    public record Notifications(List<Notification> items, long unreadCount) { }

    public record Reversal(UUID originalTransferId, UUID reversalTransferId, String status,
                           Instant createdAt) { }
}
