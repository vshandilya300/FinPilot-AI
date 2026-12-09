package com.finpilot.wallet.service;

import com.finpilot.wallet.dto.BudgetRequest;
import com.finpilot.wallet.dto.CategoryRequest;
import com.finpilot.wallet.dto.CreateTransferRequest;
import com.finpilot.wallet.dto.NotificationPreferenceRequest;
import com.finpilot.wallet.dto.PortfolioResponse;
import com.finpilot.wallet.dto.PortfolioResponse.AnalyticsSummary;
import com.finpilot.wallet.dto.PortfolioResponse.Budget;
import com.finpilot.wallet.dto.PortfolioResponse.Cashflow;
import com.finpilot.wallet.dto.PortfolioResponse.CashflowPoint;
import com.finpilot.wallet.dto.PortfolioResponse.BalanceHistory;
import com.finpilot.wallet.dto.PortfolioResponse.BalancePoint;
import com.finpilot.wallet.dto.PortfolioResponse.TransactionVolume;
import com.finpilot.wallet.dto.PortfolioResponse.VolumePoint;
import com.finpilot.wallet.dto.PortfolioResponse.Category;
import com.finpilot.wallet.dto.PortfolioResponse.CategoryBreakdown;
import com.finpilot.wallet.dto.PortfolioResponse.Insight;
import com.finpilot.wallet.dto.PortfolioResponse.Notification;
import com.finpilot.wallet.dto.PortfolioResponse.NotificationPreference;
import com.finpilot.wallet.dto.PortfolioResponse.Notifications;
import com.finpilot.wallet.dto.PortfolioResponse.TransactionDetail;
import com.finpilot.wallet.dto.PortfolioResponse.TransactionItem;
import com.finpilot.wallet.dto.PortfolioResponse.TransactionPage;
import com.finpilot.wallet.entity.Transfer;
import com.finpilot.wallet.dto.TransferResponse;
import com.finpilot.wallet.repository.TransferRepository;
import com.finpilot.wallet.repository.WalletRepository;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Service
public class PortfolioService {
    private static final BigDecimal MINOR_PER_MAJOR = new BigDecimal("100");
    private static final int MAX_DATE_RANGE_DAYS = 366;
    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_EXPORT_ROWS = 5_000;

    private final NamedParameterJdbcTemplate jdbc;
    private final WalletRepository wallets;
    private final WalletIdCache walletIdCache;
    private final TransferRepository transfers;
    private final TransferService transferService;

    public PortfolioService(NamedParameterJdbcTemplate jdbc, WalletRepository wallets, WalletIdCache walletIdCache,
                            TransferRepository transfers, TransferService transferService) {
        this.jdbc = jdbc;
        this.wallets = wallets;
        this.walletIdCache = walletIdCache;
        this.transfers = transfers;
        this.transferService = transferService;
    }

    @Transactional(readOnly = true)
    public AnalyticsSummary summary(UUID userId, Instant from, Instant to) {
        DateRange range = validateRange(from, to);
        UUID walletId = walletId(userId);
        var wallet = wallets.findById(walletId).orElseThrow();
        String currency = wallet.getCurrency();
        MapSqlParameterSource p = rangeParams(walletId, range);
        List<AnalyticsSummary> result = jdbc.query("""
                SELECT COALESCE(SUM(CASE WHEN sender_wallet_id=:wallet THEN amount_minor ELSE 0 END),0)::numeric / 100 AS sent,
                       COALESCE(SUM(CASE WHEN recipient_wallet_id=:wallet THEN amount_minor ELSE 0 END),0)::numeric / 100 AS received,
                       COUNT(*) AS transfer_count
                FROM transfers
                WHERE status='COMPLETED' AND (sender_wallet_id=:wallet OR recipient_wallet_id=:wallet)
                  AND created_at>=:from AND created_at<:to
                """, p, (rs, row) -> {
            BigDecimal sent = money(rs.getBigDecimal("sent"));
            BigDecimal received = money(rs.getBigDecimal("received"));
            return new AnalyticsSummary(currency, major(wallet.getBalanceMinor()), sent, received,
                    BigDecimal.ZERO.setScale(2), BigDecimal.ZERO.setScale(2), money(received.subtract(sent)),
                    rs.getLong("transfer_count"), BigDecimal.ZERO.setScale(2));
        });
        AnalyticsSummary totals = result.getFirst();
        List<BigDecimal> paymentTotals = jdbc.query("""
                SELECT COALESCE(SUM(CASE WHEN kind='FUNDING' THEN amount_minor ELSE 0 END),0)::numeric/100 AS funded,
                       COALESCE(SUM(CASE WHEN kind='WITHDRAWAL' THEN amount_minor ELSE 0 END),0)::numeric/100 AS withdrawn,
                       COUNT(*) AS count
                FROM payment_operations WHERE wallet_id=:wallet AND status IN ('POSTED','SETTLED')
                  AND created_at>=:from AND created_at<:to
                """, rangeParams(walletId, range), (rs, row) -> List.of(money(rs.getBigDecimal("funded")),
                money(rs.getBigDecimal("withdrawn")), BigDecimal.valueOf(rs.getLong("count")))).getFirst();
        BigDecimal funded = paymentTotals.get(0);
        BigDecimal withdrawn = paymentTotals.get(1);
        return new AnalyticsSummary(currency, major(wallet.getBalanceMinor()), totals.sent(), totals.received(), funded,
                withdrawn, money(totals.received().add(funded).subtract(totals.sent()).subtract(withdrawn)),
                totals.transferCount() + paymentTotals.get(2).longValue(), categorizedSpending(walletId, range.from, range.to));
    }

    @Transactional(readOnly = true)
    public Cashflow cashflow(UUID userId, Instant from, Instant to, String bucket) {
        DateRange range = validateRange(from, to);
        BucketDefinition definition = BucketDefinition.of(bucket);
        UUID walletId = walletId(userId);
        String currency = wallets.findById(walletId).orElseThrow().getCurrency();
        LocalDateTime first = truncate(range.from.atZone(ZoneOffset.UTC).toLocalDateTime(), bucket);
        LocalDateTime last = truncate(range.to.minusNanos(1).atZone(ZoneOffset.UTC).toLocalDateTime(), bucket);
        MapSqlParameterSource p = rangeParams(walletId, range)
                .addValue("bucket", bucket)
                .addValue("step", definition.step)
                .addValue("firstBucket", first)
                .addValue("lastBucket", last);
        List<CashflowPoint> points = jdbc.query("""
                WITH entries AS (
                    SELECT le.wallet_id,le.created_at,le.delta_minor
                    FROM ledger_entries le JOIN transfers t ON t.id=le.transfer_id WHERE t.status='COMPLETED'
                    UNION ALL
                    SELECT p.wallet_id,p.created_at,p.delta_minor
                    FROM payment_journal_entries p JOIN payment_operations o ON o.id=p.operation_id
                    WHERE p.account_type='WALLET' AND o.status IN ('POSTED','SETTLED')
                ), opening AS (
                    SELECT COALESCE(SUM(e.delta_minor),0)::numeric / 100 AS amount
                    FROM entries e WHERE e.wallet_id=:wallet AND e.created_at<:from
                ), buckets AS (
                    SELECT generate_series(CAST(:firstBucket AS timestamp), CAST(:lastBucket AS timestamp),
                                           CAST(:step AS interval)) AS bucket
                ), flow AS (
                    SELECT date_trunc(:bucket, e.created_at AT TIME ZONE 'UTC') AS bucket,
                           COALESCE(SUM(CASE WHEN e.delta_minor>0 THEN e.delta_minor ELSE 0 END),0)::numeric / 100 AS inflow,
                           COALESCE(SUM(CASE WHEN e.delta_minor<0 THEN -e.delta_minor ELSE 0 END),0)::numeric / 100 AS outflow
                    FROM entries e WHERE e.wallet_id=:wallet AND e.created_at>=:from AND e.created_at<:to
                    GROUP BY 1
                ), combined AS (
                    SELECT b.bucket, COALESCE(f.inflow,0) AS inflow, COALESCE(f.outflow,0) AS outflow
                    FROM buckets b LEFT JOIN flow f ON f.bucket=b.bucket
                )
                SELECT c.bucket, c.inflow, c.outflow,
                       c.inflow-c.outflow AS net_flow,
                       (SELECT amount FROM opening) + SUM(c.inflow-c.outflow) OVER (ORDER BY c.bucket) AS balance
                FROM combined c ORDER BY c.bucket
                """, p, (rs, row) -> new CashflowPoint(
                rs.getTimestamp("bucket").toInstant().atZone(ZoneOffset.UTC).toLocalDate(),
                money(rs.getBigDecimal("inflow")), money(rs.getBigDecimal("outflow")),
                money(rs.getBigDecimal("net_flow")), money(rs.getBigDecimal("balance"))));
        return new Cashflow(currency, bucket, points);
    }

    @Transactional(readOnly = true)
    public BalanceHistory balanceHistory(UUID userId, Instant from, Instant to, String bucket) {
        Cashflow cashflow = cashflow(userId, from, to, bucket);
        return new BalanceHistory(cashflow.currency(), bucket, cashflow.points().stream()
                .map(point -> new BalancePoint(point.date(), point.balance())).toList());
    }

    @Transactional(readOnly = true)
    public TransactionVolume volume(UUID userId, Instant from, Instant to, String bucket) {
        DateRange range = validateRange(from, to);
        BucketDefinition definition = BucketDefinition.of(bucket);
        UUID walletId = walletId(userId);
        String currency = wallets.findById(walletId).orElseThrow().getCurrency();
        LocalDateTime first = truncate(range.from.atZone(ZoneOffset.UTC).toLocalDateTime(), bucket);
        LocalDateTime last = truncate(range.to.minusNanos(1).atZone(ZoneOffset.UTC).toLocalDateTime(), bucket);
        MapSqlParameterSource p = rangeParams(walletId, range).addValue("bucket", bucket).addValue("step", definition.step)
                .addValue("firstBucket", first).addValue("lastBucket", last);
        List<VolumePoint> points = jdbc.query("""
                WITH buckets AS (
                    SELECT generate_series(CAST(:firstBucket AS timestamp),CAST(:lastBucket AS timestamp),CAST(:step AS interval)) AS bucket
                ), counts AS (
                    SELECT date_trunc(:bucket,t.created_at AT TIME ZONE 'UTC') AS bucket,
                           COUNT(*) FILTER (WHERE t.recipient_wallet_id=:wallet) AS incoming,
                           COUNT(*) FILTER (WHERE t.sender_wallet_id=:wallet) AS outgoing,
                           0::bigint AS funding,0::bigint AS withdrawal
                    FROM transfers t WHERE t.status='COMPLETED' AND (t.sender_wallet_id=:wallet OR t.recipient_wallet_id=:wallet)
                      AND t.created_at>=:from AND t.created_at<:to GROUP BY 1
                    UNION ALL
                    SELECT date_trunc(:bucket,o.created_at AT TIME ZONE 'UTC') AS bucket,
                           0::bigint,0::bigint,
                           COUNT(*) FILTER (WHERE o.kind='FUNDING') AS funding,
                           COUNT(*) FILTER (WHERE o.kind='WITHDRAWAL') AS withdrawal
                    FROM payment_operations o WHERE o.wallet_id=:wallet AND o.status IN ('POSTED','SETTLED')
                      AND o.created_at>=:from AND o.created_at<:to GROUP BY 1
                ), totals AS (
                    SELECT bucket,SUM(incoming) incoming,SUM(outgoing) outgoing,SUM(funding) funding,SUM(withdrawal) withdrawal
                    FROM counts GROUP BY bucket
                )
                SELECT b.bucket,COALESCE(t.incoming,0) incoming,COALESCE(t.outgoing,0) outgoing,
                       COALESCE(t.funding,0) funding,COALESCE(t.withdrawal,0) withdrawal
                FROM buckets b LEFT JOIN totals t ON t.bucket=b.bucket ORDER BY b.bucket
                """, p, (rs, row) -> new VolumePoint(rs.getTimestamp("bucket").toInstant().atZone(ZoneOffset.UTC).toLocalDate(),
                rs.getLong("incoming"), rs.getLong("outgoing"), rs.getLong("funding"), rs.getLong("withdrawal")));
        return new TransactionVolume(currency, bucket, points);
    }

    @Transactional(readOnly = true)
    public TransactionPage transactions(UUID userId, TransactionFilter filter) {
        UUID walletId = walletId(userId);
        List<TransactionItem> fetched = queryTransactions(walletId, userId, filter, filter.limit + 1, true);
        boolean more = fetched.size() > filter.limit;
        List<TransactionItem> items = more ? fetched.subList(0, filter.limit) : fetched;
        String next = more && !items.isEmpty() ? encodeCursor(items.getLast().createdAt(), items.getLast().id()) : null;
        return new TransactionPage(items, next, more, filter.limit, filter.sort);
    }

    @Transactional(readOnly = true)
    public TransactionDetail transaction(UUID userId, UUID transactionId) {
        UUID walletId = walletId(userId);
        List<TransactionDetail> result = jdbc.query("""
                SELECT t.id, t.sender_wallet_id, t.recipient_wallet_id, t.amount_minor, t.currency, t.status,
                       t.created_at, CASE WHEN t.sender_wallet_id=:wallet THEN 'OUTGOING' ELSE 'INCOMING' END AS direction,
                       COALESCE(sr.alias,'Wallet •' || RIGHT((CASE WHEN t.sender_wallet_id=:wallet THEN t.recipient_wallet_id ELSE t.sender_wallet_id END)::text,8)) AS counterparty,
                       COALESCE((SELECT le.delta_minor FROM ledger_entries le WHERE le.transfer_id=t.id AND le.wallet_id=:wallet),0)::numeric/100 AS ledger_impact,
                       tc.category_id, c.name AS category_name,
                       (SELECT tr.reversal_transfer_id FROM transfer_reversals tr WHERE tr.original_transfer_id=t.id) AS reversal_id,
                       EXISTS(SELECT 1 FROM transfer_reversals tr WHERE tr.original_transfer_id=t.id) AS reversed
                FROM transfers t
                LEFT JOIN transfer_categories tc ON tc.transfer_id=t.id AND tc.wallet_id=:wallet
                LEFT JOIN categories c ON c.id=tc.category_id
                LEFT JOIN saved_recipients sr ON sr.owner_user_id=:user AND sr.recipient_wallet_id=
                    CASE WHEN t.sender_wallet_id=:wallet THEN t.recipient_wallet_id ELSE t.sender_wallet_id END AND sr.archived_at IS NULL
                WHERE t.id=:id AND (t.sender_wallet_id=:wallet OR t.recipient_wallet_id=:wallet)
                """, new MapSqlParameterSource().addValue("wallet", walletId).addValue("user", userId).addValue("id", transactionId),
                (rs, row) -> new TransactionDetail(rs.getObject("id", UUID.class), rs.getString("direction"),
                        major(rs.getLong("amount_minor")), rs.getString("currency"), rs.getString("status"),
                        instant(rs, "created_at"), rs.getString("counterparty"),
                        money(rs.getBigDecimal("ledger_impact")), rs.getObject("category_id", UUID.class),
                        rs.getString("category_name"), rs.getObject("reversal_id", UUID.class), rs.getBoolean("reversed")));
        if (result.isEmpty()) throw notFound("Transaction not found");
        return result.getFirst();
    }

    @Transactional(readOnly = true)
    public String receipt(UUID userId, UUID transactionId) {
        TransactionDetail detail = transaction(userId, transactionId);
        String type = "INCOMING".equals(detail.direction()) ? "Wallet transfer received" : "Wallet transfer sent";
        String counterparty = detail.counterpartyLabel().replaceAll("[\\r\\n\\p{Cntrl}]", " ");
        return "FINPILOT DEMO RECEIPT\n"
                + "SIMULATED / NOT A BANK RECEIPT\n\n"
                + "Reference: " + detail.id() + "\n"
                + "Type: " + type + "\n"
                + "Status: " + detail.status() + "\n"
                + "Amount: " + detail.amount().toPlainString() + " " + detail.currency() + "\n"
                + "Counterparty: " + counterparty + "\n"
                + "Recorded at: " + detail.createdAt() + "\n"
                + "Ledger impact: " + detail.ledgerImpact().toPlainString() + " " + detail.currency() + "\n\n"
                + "This document describes a simulated FinPilot wallet transfer. No bank, payment network, deposit, or payout was involved.\n";
    }

    @Transactional(readOnly = true)
    public String exportTransactions(UUID userId, TransactionFilter filter) {
        UUID walletId = walletId(userId);
        List<TransactionItem> rows = queryTransactions(walletId, userId, filter.withoutCursor(), MAX_EXPORT_ROWS + 1, false);
        if (rows.size() > MAX_EXPORT_ROWS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Export is limited to 5,000 rows; narrow the filters");
        }
        StringBuilder csv = new StringBuilder("transfer_id,direction,amount,currency,status,created_at,counterparty,category\r\n");
        for (TransactionItem row : rows) {
            csv.append(csv(row.id().toString())).append(',').append(csv(row.direction())).append(',')
                    .append(row.amount().toPlainString()).append(',').append(csv(row.currency())).append(',')
                    .append(csv(row.status())).append(',').append(csv(row.createdAt().toString())).append(',')
                    .append(csv(row.counterpartyLabel())).append(',').append(csv(row.categoryName() == null ? "" : row.categoryName()))
                    .append("\r\n");
        }
        return csv.toString();
    }

    @Transactional(readOnly = true)
    public CategoryBreakdown categories(UUID userId, YearMonth month) {
        UUID walletId = walletId(userId);
        LocalDate currentStart = month.atDay(1);
        LocalDate nextStart = month.plusMonths(1).atDay(1);
        LocalDate priorStart = month.minusMonths(1).atDay(1);
        String currency = wallets.findById(walletId).orElseThrow().getCurrency();
        MapSqlParameterSource p = new MapSqlParameterSource().addValue("wallet", walletId)
                .addValue("month", java.sql.Timestamp.from(currentStart.atStartOfDay().toInstant(ZoneOffset.UTC)))
                .addValue("next", java.sql.Timestamp.from(nextStart.atStartOfDay().toInstant(ZoneOffset.UTC)))
                .addValue("prior", java.sql.Timestamp.from(priorStart.atStartOfDay().toInstant(ZoneOffset.UTC)));
        List<Category> values = jdbc.query("""
                SELECT c.id, c.name, c.kind, c.color, c.is_system,
                       COALESCE(SUM(CASE WHEN t.created_at>=:month AND t.created_at<:next THEN t.amount_minor ELSE 0 END),0)::numeric/100 AS spending,
                       COALESCE(SUM(CASE WHEN t.created_at>=:prior AND t.created_at<:month THEN t.amount_minor ELSE 0 END),0)::numeric/100 AS prior_spending
                FROM categories c
                LEFT JOIN transfer_categories tc ON tc.category_id=c.id AND tc.wallet_id=:wallet
                LEFT JOIN transfers t ON t.id=tc.transfer_id AND t.status='COMPLETED' AND t.sender_wallet_id=:wallet
                WHERE c.kind='EXPENSE' AND (c.is_system=TRUE OR c.owner_user_id=:userId)
                  AND c.is_archived=FALSE
                GROUP BY c.id ORDER BY spending DESC, c.name
                """, p.addValue("userId", ownerUserId(walletId)), (rs, row) -> new Category(
                rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("kind"), rs.getString("color"),
                rs.getBoolean("is_system"), money(rs.getBigDecimal("spending")), money(rs.getBigDecimal("prior_spending"))));
        return new CategoryBreakdown(currency, currentStart, values);
    }

    @Transactional
    public Category createCategory(UUID userId, CategoryRequest request) {
        String name = request.name().trim();
        if (name.length() > 80 || name.isBlank()) throw badRequest("Category name is required");
        if (!Set.of("EXPENSE", "INCOME").contains(request.kind())) throw badRequest("Category kind must be EXPENSE or INCOME");
        UUID id = UUID.randomUUID();
        try {
            jdbc.update("INSERT INTO categories(id,owner_user_id,name,kind,color,is_system) VALUES(:id,:user,:name,:kind,:color,FALSE)",
                    new MapSqlParameterSource().addValue("id", id).addValue("user", userId).addValue("name", name)
                            .addValue("kind", request.kind()).addValue("color", request.color() == null ? "#6B8F71" : request.color()));
        } catch (DataAccessException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A category with this name already exists");
        }
        return new Category(id, name, request.kind(), request.color() == null ? "#6B8F71" : request.color(), false,
                BigDecimal.ZERO.setScale(2), BigDecimal.ZERO.setScale(2));
    }

    @Transactional
    public void assignCategory(UUID userId, UUID transactionId, UUID categoryId) {
        UUID walletId = walletId(userId);
        String direction = direction(walletId, transactionId);
        String categoryKind = categoryKind(userId, categoryId);
        if (direction.equals("OUTGOING") && !Set.of("EXPENSE", "TRANSFER").contains(categoryKind)
                || direction.equals("INCOMING") && !Set.of("INCOME", "TRANSFER").contains(categoryKind)) {
            throw badRequest("Category type does not match the transfer direction");
        }
        jdbc.update("""
                INSERT INTO transfer_categories(transfer_id,wallet_id,category_id) VALUES(:transfer,:wallet,:category)
                ON CONFLICT(transfer_id,wallet_id) DO UPDATE SET category_id=EXCLUDED.category_id, created_at=CURRENT_TIMESTAMP
                """, new MapSqlParameterSource().addValue("transfer", transactionId).addValue("wallet", walletId).addValue("category", categoryId));
    }

    @Transactional
    public void clearCategory(UUID userId, UUID transactionId) {
        UUID walletId = walletId(userId);
        direction(walletId, transactionId);
        jdbc.update("DELETE FROM transfer_categories WHERE transfer_id=:transfer AND wallet_id=:wallet",
                new MapSqlParameterSource().addValue("transfer", transactionId).addValue("wallet", walletId));
    }

    @Transactional(readOnly = true)
    public List<Budget> budgets(UUID userId, YearMonth month) {
        UUID walletId = walletId(userId);
        return budgetsForWallet(userId, walletId, month);
    }

    @Transactional
    public List<Budget> saveBudget(UUID userId, BudgetRequest request) {
        YearMonth month;
        try { month = YearMonth.parse(request.month()); }
        catch (RuntimeException exception) { throw badRequest("month must use YYYY-MM format"); }
        UUID walletId = walletId(userId);
        String currency = wallets.findById(walletId).orElseThrow().getCurrency();
        String kind = categoryKind(userId, request.categoryId());
        if (!"EXPENSE".equals(kind)) throw badRequest("Budgets can only be set for expense categories");
        BigDecimal amount = request.amountLimit().setScale(2, RoundingMode.UNNECESSARY);
        jdbc.update("""
                INSERT INTO budgets(id,wallet_id,category_id,month_start,amount_limit,currency)
                VALUES(:id,:wallet,:category,:month,:amount,:currency)
                ON CONFLICT(wallet_id,category_id,month_start) DO UPDATE
                SET amount_limit=EXCLUDED.amount_limit,currency=EXCLUDED.currency,updated_at=CURRENT_TIMESTAMP
                """, new MapSqlParameterSource().addValue("id", UUID.randomUUID()).addValue("wallet", walletId)
                .addValue("category", request.categoryId()).addValue("month", month.atDay(1))
                .addValue("amount", amount).addValue("currency", currency));
        return budgetsForWallet(userId, walletId, month);
    }

    @Transactional
    public List<Budget> deleteBudget(UUID userId, UUID categoryId, YearMonth month) {
        UUID walletId = walletId(userId);
        jdbc.update("DELETE FROM budgets WHERE wallet_id=:wallet AND category_id=:category AND month_start=:month",
                new MapSqlParameterSource().addValue("wallet", walletId).addValue("category", categoryId)
                        .addValue("month", month.atDay(1)));
        return budgetsForWallet(userId, walletId, month);
    }

    @Transactional(readOnly = true)
    public List<Insight> insights(UUID userId, YearMonth month) {
        UUID walletId = walletId(userId);
        String currency = wallets.findById(walletId).orElseThrow().getCurrency();
        LocalDate start = month.atDay(1);
        LocalDate next = month.plusMonths(1).atDay(1);
        LocalDate prior = month.minusMonths(1).atDay(1);
        MapSqlParameterSource p = new MapSqlParameterSource().addValue("wallet", walletId)
                .addValue("start", start.atStartOfDay().toInstant(ZoneOffset.UTC))
                .addValue("next", next.atStartOfDay().toInstant(ZoneOffset.UTC))
                .addValue("prior", prior.atStartOfDay().toInstant(ZoneOffset.UTC));
        List<Insight> result = new ArrayList<>();
        jdbc.query("""
                SELECT c.name, COALESCE(SUM(CASE WHEN t.created_at>=:start THEN t.amount_minor ELSE 0 END),0)::numeric/100 AS current_total,
                       COALESCE(SUM(CASE WHEN t.created_at<:start THEN t.amount_minor ELSE 0 END),0)::numeric/100 AS prior_total
                FROM transfer_categories tc JOIN categories c ON c.id=tc.category_id
                JOIN transfers t ON t.id=tc.transfer_id
                WHERE tc.wallet_id=:wallet AND t.sender_wallet_id=:wallet AND t.status='COMPLETED'
                  AND c.kind='EXPENSE' AND t.created_at>=:prior AND t.created_at<:next
                GROUP BY c.id,c.name ORDER BY current_total DESC LIMIT 1
                """, p, rs -> {
            if (rs.next()) {
                BigDecimal current = money(rs.getBigDecimal("current_total"));
                BigDecimal previous = money(rs.getBigDecimal("prior_total"));
                result.add(new Insight("top-category", "TOP_CATEGORY", "Largest categorized expense",
                        rs.getString("name") + " is your highest categorized spend this month.", "INFO", current, currency));
            }
        });

        BigDecimal currentSpend = categorizedSpending(walletId,
                start.atStartOfDay().toInstant(ZoneOffset.UTC), next.atStartOfDay().toInstant(ZoneOffset.UTC));
        BigDecimal previousSpend = categorizedSpending(walletId,
                prior.atStartOfDay().toInstant(ZoneOffset.UTC), start.atStartOfDay().toInstant(ZoneOffset.UTC));
        if (previousSpend.signum() > 0) {
            BigDecimal change = currentSpend.subtract(previousSpend).multiply(new BigDecimal("100"))
                    .divide(previousSpend, 1, RoundingMode.HALF_UP);
            result.add(new Insight("month-change", "MONTH_COMPARISON", "Categorized spend vs last month",
                    (change.signum() >= 0 ? "Up " : "Down ") + change.abs().toPlainString() + "% compared with last month.",
                    change.compareTo(new BigDecimal("20")) >= 0 ? "WARNING" : "INFO", currentSpend, currency));
        }

        jdbc.query("""
                SELECT RIGHT(t.recipient_wallet_id::text,8) AS counterparty, COUNT(*) AS transfer_count,
                       COALESCE(SUM(t.amount_minor),0)::numeric/100 AS amount
                FROM transfers t WHERE t.sender_wallet_id=:wallet AND t.status='COMPLETED'
                  AND t.created_at>=:start AND t.created_at<:next
                GROUP BY t.recipient_wallet_id HAVING COUNT(*)>=3 ORDER BY transfer_count DESC LIMIT 3
                """, new MapSqlParameterSource().addValue("wallet", walletId).addValue("start", p.getValue("start"))
                .addValue("next", p.getValue("next")), rs -> {
            while (rs.next()) result.add(new Insight("repeat-" + rs.getString("counterparty"), "REPEATED_TRANSFER",
                    "Frequent transfer", "You sent money to wallet •" + rs.getString("counterparty") + " "
                    + rs.getInt("transfer_count") + " times this month.", "INFO", money(rs.getBigDecimal("amount")), currency));
        });

        for (Budget budget : budgetsForWallet(userId, walletId, month)) {
            BigDecimal ratio = budget.percentUsed();
            if (ratio.compareTo(new BigDecimal("80")) >= 0) {
                boolean exceeded = ratio.compareTo(new BigDecimal("100")) >= 0;
                result.add(new Insight("budget-" + budget.id(), "BUDGET_THRESHOLD", exceeded ? "Budget reached" : "Budget at 80%",
                        budget.categoryName() + " is at " + ratio.setScale(0, RoundingMode.HALF_UP).toPlainString() + "% of its budget.",
                        exceeded ? "WARNING" : "NOTICE", budget.spent(), currency));
            }
        }

        NotificationPreference preference = notificationPreference(userId);
        if (preference.enabled() && preference.transferThreshold() != null) {
            List<BigDecimal> largeTransfers = jdbc.query("""
                    SELECT DISTINCT amount_minor::numeric/100 AS amount FROM transfers
                    WHERE (sender_wallet_id=:wallet OR recipient_wallet_id=:wallet) AND status='COMPLETED'
                      AND created_at>=:start AND created_at<:next AND amount_minor::numeric/100>=:threshold
                    ORDER BY amount DESC LIMIT 3
                    """, new MapSqlParameterSource().addValue("wallet", walletId).addValue("start", p.getValue("start"))
                    .addValue("next", p.getValue("next")).addValue("threshold", preference.transferThreshold()),
                    (rs, row) -> money(rs.getBigDecimal("amount")));
            for (BigDecimal amount : largeTransfers) result.add(new Insight("threshold-" + amount, "THRESHOLD_ALERT",
                    "Transfer threshold reached", "A completed transfer met your configured amount threshold.", "NOTICE", amount, currency));
        }
        return result;
    }

    @Transactional(readOnly = true)
    public NotificationPreference notificationPreference(UUID userId) {
        List<NotificationPreference> values = jdbc.query("SELECT enabled,transfer_threshold FROM notification_preferences WHERE user_id=:user",
                new MapSqlParameterSource().addValue("user", userId),
                (rs, row) -> new NotificationPreference(rs.getBoolean("enabled"), rs.getBigDecimal("transfer_threshold")));
        return values.isEmpty() ? new NotificationPreference(true, null) : values.getFirst();
    }

    @Transactional
    public NotificationPreference saveNotificationPreference(UUID userId, NotificationPreferenceRequest request) {
        jdbc.update("""
                INSERT INTO notification_preferences(user_id,enabled,transfer_threshold) VALUES(:user,:enabled,:threshold)
                ON CONFLICT(user_id) DO UPDATE SET enabled=EXCLUDED.enabled,transfer_threshold=EXCLUDED.transfer_threshold,updated_at=CURRENT_TIMESTAMP
                """, new MapSqlParameterSource().addValue("user", userId).addValue("enabled", request.enabled())
                .addValue("threshold", request.transferThreshold()));
        return notificationPreference(userId);
    }

    @Transactional(readOnly = true)
    public Notifications notifications(UUID userId, int limit) {
        if (limit < 1 || limit > 100) throw badRequest("limit must be between 1 and 100");
        MapSqlParameterSource p = new MapSqlParameterSource().addValue("user", userId).addValue("limit", limit);
        List<Notification> values = jdbc.query("""
                SELECT id,title,message,transfer_id,created_at,read_at FROM notifications
                WHERE user_id=:user ORDER BY created_at DESC,id DESC LIMIT :limit
                """, p, (rs, row) -> new Notification(rs.getObject("id", UUID.class), rs.getString("title"),
                rs.getString("message"), rs.getObject("transfer_id", UUID.class), instant(rs, "created_at"), instantNullable(rs, "read_at")));
        Long unread = jdbc.queryForObject("SELECT COUNT(*) FROM notifications WHERE user_id=:user AND read_at IS NULL",
                new MapSqlParameterSource().addValue("user", userId), Long.class);
        return new Notifications(values, unread == null ? 0 : unread);
    }

    @Transactional
    public void markNotificationsRead(UUID userId) {
        jdbc.update("UPDATE notifications SET read_at=CURRENT_TIMESTAMP WHERE user_id=:user AND read_at IS NULL",
                new MapSqlParameterSource().addValue("user", userId));
    }

    @Transactional
    public PortfolioResponse.Reversal reverseTransaction(UUID userId, UUID transactionId, String idempotencyKey) {
        UUID walletId = walletId(userId);
        List<PortfolioResponse.Reversal> existing = jdbc.query("""
                SELECT r.original_transfer_id,r.reversal_transfer_id,t.status,t.created_at
                FROM transfer_reversals r JOIN transfers t ON t.id=r.reversal_transfer_id
                WHERE r.original_transfer_id=:id AND r.initiated_by_user_id=:user
                """, new MapSqlParameterSource().addValue("id", transactionId).addValue("user", userId),
                (rs, row) -> new PortfolioResponse.Reversal(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), instant(rs, "created_at")));
        if (!existing.isEmpty()) return existing.getFirst();
        List<Object[]> original = jdbc.query("""
                SELECT sender_wallet_id,recipient_wallet_id,amount_minor,status FROM transfers
                WHERE id=:id AND (sender_wallet_id=:wallet OR recipient_wallet_id=:wallet)
                """, new MapSqlParameterSource().addValue("id", transactionId).addValue("wallet", walletId),
                (rs, row) -> new Object[]{rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getLong(3), rs.getString(4)});
        if (original.isEmpty()) throw notFound("Transaction not found");
        Object[] transfer = original.getFirst();
        if (!"COMPLETED".equals(transfer[3])) throw badRequest("Only completed transfers can be reversed");
        UUID destination = walletId.equals(transfer[0]) ? (UUID) transfer[1] : (UUID) transfer[0];
        TransferResponse reversal = transferService.transfer(userId,
                new CreateTransferRequest(destination, (long) transfer[2]), idempotencyKey);
        jdbc.update("INSERT INTO transfer_reversals(original_transfer_id,reversal_transfer_id,initiated_by_user_id) VALUES(:original,:reversal,:user)",
                new MapSqlParameterSource().addValue("original", transactionId).addValue("reversal", reversal.id()).addValue("user", userId));
        return new PortfolioResponse.Reversal(transactionId, reversal.id(), reversal.status(), reversal.createdAt());
    }

    private List<TransactionItem> queryTransactions(UUID walletId, UUID userId, TransactionFilter filter, int rowLimit, boolean includeCursor) {
        validateFilter(filter, includeCursor);
        String order = "NEWEST".equals(filter.sort) ? "DESC" : "ASC";
        StringBuilder sql = new StringBuilder("""
                SELECT t.id,t.sender_wallet_id,t.recipient_wallet_id,t.amount_minor,t.currency,t.status,t.created_at,
                       CASE WHEN t.sender_wallet_id=:wallet THEN 'OUTGOING' ELSE 'INCOMING' END AS direction,
                       COALESCE(sr.alias,'Wallet •' || RIGHT((CASE WHEN t.sender_wallet_id=:wallet THEN t.recipient_wallet_id ELSE t.sender_wallet_id END)::text,8)) AS counterparty,
                       tc.category_id,c.name AS category_name,
                       EXISTS(SELECT 1 FROM transfer_reversals r WHERE r.original_transfer_id=t.id) AS reversed
                FROM transfers t
                LEFT JOIN transfer_categories tc ON tc.transfer_id=t.id AND tc.wallet_id=:wallet
                LEFT JOIN categories c ON c.id=tc.category_id
                LEFT JOIN saved_recipients sr ON sr.owner_user_id=:user AND sr.recipient_wallet_id=
                    CASE WHEN t.sender_wallet_id=:wallet THEN t.recipient_wallet_id ELSE t.sender_wallet_id END AND sr.archived_at IS NULL
                WHERE (t.sender_wallet_id=:wallet OR t.recipient_wallet_id=:wallet)
                """);
        MapSqlParameterSource p = new MapSqlParameterSource().addValue("wallet", walletId).addValue("user", userId)
                .addValue("limit", rowLimit);
        if (filter.status != null && !filter.status.isBlank()) {
            if (!Set.of("COMPLETED", "PENDING", "FAILED").contains(filter.status.toUpperCase(Locale.ROOT))) throw badRequest("Unsupported transfer status");
            sql.append(" AND t.status=:status"); p.addValue("status", filter.status.toUpperCase(Locale.ROOT));
        }
        if (filter.direction != null && !filter.direction.isBlank()) {
            String direction = filter.direction.toUpperCase(Locale.ROOT);
            if (!Set.of("INCOMING", "OUTGOING").contains(direction)) throw badRequest("direction must be INCOMING or OUTGOING");
            sql.append(direction.equals("OUTGOING") ? " AND t.sender_wallet_id=:wallet" : " AND t.recipient_wallet_id=:wallet");
        }
        if (filter.from != null) { sql.append(" AND t.created_at>=:from"); p.addValue("from", java.sql.Timestamp.from(filter.from)); }
        if (filter.to != null) { sql.append(" AND t.created_at<:to"); p.addValue("to", java.sql.Timestamp.from(filter.to)); }
        if (filter.minAmount != null) { sql.append(" AND t.amount_minor>=:min"); p.addValue("min", toMinor(filter.minAmount)); }
        if (filter.maxAmount != null) { sql.append(" AND t.amount_minor<=:max"); p.addValue("max", toMinor(filter.maxAmount)); }
        if (filter.search != null && !filter.search.isBlank()) {
            sql.append(" AND (t.id::text ILIKE :search OR t.sender_wallet_id::text ILIKE :search OR t.recipient_wallet_id::text ILIKE :search OR c.name ILIKE :search)");
            p.addValue("search", "%" + filter.search.trim().replace("%", "\\%").replace("_", "\\_") + "%");
        }
        if (includeCursor && filter.cursor != null && !filter.cursor.isBlank()) {
            Cursor cursor = decodeCursor(filter.cursor);
            sql.append(order.equals("DESC") ? " AND (t.created_at,t.id)<(:cursorTime,:cursorId)" : " AND (t.created_at,t.id)>(:cursorTime,:cursorId)");
            p.addValue("cursorTime", cursor.createdAt).addValue("cursorId", cursor.id);
        }
        sql.append(" ORDER BY t.created_at ").append(order).append(",t.id ").append(order).append(" LIMIT :limit");
        return jdbc.query(sql.toString(), p, (rs, row) -> transactionItem(rs));
    }

    private List<Budget> budgetsForWallet(UUID userId, UUID walletId, YearMonth month) {
        LocalDate start = month.atDay(1);
        LocalDate next = month.plusMonths(1).atDay(1);
        MapSqlParameterSource p = new MapSqlParameterSource().addValue("wallet", walletId).addValue("user", userId)
                .addValue("month", start).addValue("from", java.sql.Timestamp.from(start.atStartOfDay().toInstant(ZoneOffset.UTC)))
                .addValue("to", java.sql.Timestamp.from(next.atStartOfDay().toInstant(ZoneOffset.UTC)));
        return jdbc.query("""
                SELECT b.id,b.category_id,c.name,c.color,b.month_start,b.amount_limit,b.currency,
                       COALESCE(SUM(t.amount_minor),0)::numeric/100 AS spent
                FROM budgets b JOIN categories c ON c.id=b.category_id
                LEFT JOIN transfer_categories tc ON tc.category_id=b.category_id AND tc.wallet_id=b.wallet_id
                LEFT JOIN transfers t ON t.id=tc.transfer_id AND t.sender_wallet_id=b.wallet_id AND t.status='COMPLETED'
                    AND t.created_at>=:from AND t.created_at<:to
                WHERE b.wallet_id=:wallet AND b.month_start=:month
                GROUP BY b.id,c.id ORDER BY c.name
                """, p, (rs, row) -> {
            BigDecimal limit = money(rs.getBigDecimal("amount_limit"));
            BigDecimal spent = money(rs.getBigDecimal("spent"));
            BigDecimal ratio = limit.signum() == 0 ? BigDecimal.ZERO : spent.multiply(new BigDecimal("100"))
                    .divide(limit, 2, RoundingMode.HALF_UP);
            String status = ratio.compareTo(new BigDecimal("100")) >= 0 ? "EXCEEDED"
                    : ratio.compareTo(new BigDecimal("80")) >= 0 ? "NEAR_LIMIT" : "ON_TRACK";
            return new Budget(rs.getObject("id", UUID.class), rs.getObject("category_id", UUID.class),
                    rs.getString("name"), rs.getString("color"), rs.getDate("month_start").toLocalDate(),
                    limit, spent, money(limit.subtract(spent)), ratio, rs.getString("currency"), status);
        });
    }

    private BigDecimal categorizedSpending(UUID walletId, Instant from, Instant to) {
        BigDecimal total = jdbc.queryForObject("""
                SELECT COALESCE(SUM(t.amount_minor),0)::numeric/100 FROM transfers t
                JOIN transfer_categories tc ON tc.transfer_id=t.id AND tc.wallet_id=:wallet
                JOIN categories c ON c.id=tc.category_id
                WHERE t.sender_wallet_id=:wallet AND t.status='COMPLETED' AND c.kind='EXPENSE'
                  AND t.created_at>=:from AND t.created_at<:to
                """, new MapSqlParameterSource().addValue("wallet", walletId).addValue("from", java.sql.Timestamp.from(from))
                .addValue("to", java.sql.Timestamp.from(to)), BigDecimal.class);
        return money(total);
    }

    private UUID walletId(UUID userId) {
        return walletIdCache.getWalletId(userId, () -> wallets.findWalletIdByUserId(userId))
                .orElseThrow(() -> notFound("Wallet not found"));
    }

    private UUID ownerUserId(UUID walletId) {
        return wallets.findById(walletId).orElseThrow(() -> notFound("Wallet not found")).getUserId();
    }

    private String direction(UUID walletId, UUID transactionId) {
        List<String> result = jdbc.query("""
                SELECT CASE WHEN sender_wallet_id=:wallet THEN 'OUTGOING' ELSE 'INCOMING' END
                FROM transfers WHERE id=:id AND (sender_wallet_id=:wallet OR recipient_wallet_id=:wallet)
                """, new MapSqlParameterSource().addValue("wallet", walletId).addValue("id", transactionId),
                (rs, row) -> rs.getString(1));
        if (result.isEmpty()) throw notFound("Transaction not found");
        return result.getFirst();
    }

    private String categoryKind(UUID userId, UUID categoryId) {
        List<String> result = jdbc.query("SELECT kind FROM categories WHERE id=:id AND is_archived=FALSE AND (is_system=TRUE OR owner_user_id=:user)",
                new MapSqlParameterSource().addValue("id", categoryId).addValue("user", userId), (rs, row) -> rs.getString(1));
        if (result.isEmpty()) throw notFound("Category not found");
        return result.getFirst();
    }

    private static TransactionItem transactionItem(ResultSet rs) throws SQLException {
        return new TransactionItem(rs.getObject("id", UUID.class), rs.getString("direction"),
                major(rs.getLong("amount_minor")), rs.getString("currency"), rs.getString("status"),
                instant(rs, "created_at"), rs.getString("counterparty"), rs.getObject("category_id", UUID.class),
                rs.getString("category_name"), rs.getBoolean("reversed"));
    }

    private static MapSqlParameterSource rangeParams(UUID walletId, DateRange range) {
        return new MapSqlParameterSource().addValue("wallet", walletId)
                .addValue("from", java.sql.Timestamp.from(range.from)).addValue("to", java.sql.Timestamp.from(range.to));
    }

    private static DateRange validateRange(Instant from, Instant to) {
        if (from == null || to == null || !from.isBefore(to)) throw badRequest("from and to must define a valid UTC interval");
        if (from.plusSeconds(MAX_DATE_RANGE_DAYS * 86_400L).isBefore(to)) throw badRequest("Date range is limited to 366 days");
        return new DateRange(from, to);
    }

    private static void validateFilter(TransactionFilter filter, boolean paged) {
        if (filter.limit < 1 || (paged && filter.limit > MAX_PAGE_SIZE)
                || (!paged && filter.limit > MAX_EXPORT_ROWS + 1)) {
            throw badRequest(paged ? "limit must be between 1 and 100" : "Export row limit is invalid");
        }
        if (!Set.of("NEWEST", "OLDEST").contains(filter.sort)) throw badRequest("sort must be NEWEST or OLDEST");
        if (filter.from != null && filter.to != null && !filter.from.isBefore(filter.to)) throw badRequest("from must be before to");
        if (filter.from != null && filter.to != null && filter.from.plusSeconds(MAX_DATE_RANGE_DAYS * 86_400L).isBefore(filter.to)) throw badRequest("Date range is limited to 366 days");
        if (filter.minAmount != null && filter.minAmount.signum() < 0 || filter.maxAmount != null && filter.maxAmount.signum() < 0) throw badRequest("Amount filters cannot be negative");
        if (filter.minAmount != null && filter.maxAmount != null && filter.minAmount.compareTo(filter.maxAmount) > 0) throw badRequest("minAmount must not exceed maxAmount");
        if (filter.search != null && filter.search.length() > 100) throw badRequest("search is limited to 100 characters");
    }

    private static LocalDateTime truncate(LocalDateTime value, String bucket) {
        return switch (bucket) {
            case "day" -> value.toLocalDate().atStartOfDay();
            case "week" -> value.toLocalDate().minusDays(value.getDayOfWeek().getValue() - 1L).atStartOfDay();
            case "month" -> value.toLocalDate().withDayOfMonth(1).atStartOfDay();
            default -> throw badRequest("bucket must be day, week or month");
        };
    }

    private static BigDecimal toMinor(BigDecimal major) {
        try { return major.movePointRight(2).setScale(0, RoundingMode.UNNECESSARY); }
        catch (ArithmeticException exception) { throw badRequest("Amounts support at most two decimal places"); }
    }

    private static BigDecimal major(long minor) { return BigDecimal.valueOf(minor, 2).setScale(2); }
    private static BigDecimal money(BigDecimal value) { return value == null ? BigDecimal.ZERO.setScale(2) : value.setScale(2, RoundingMode.HALF_UP); }
    private static Instant instant(ResultSet rs, String column) throws SQLException { return rs.getTimestamp(column).toInstant(); }
    private static Instant instantNullable(ResultSet rs, String column) throws SQLException { var timestamp = rs.getTimestamp(column); return timestamp == null ? null : timestamp.toInstant(); }

    private static String encodeCursor(Instant createdAt, UUID id) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString((createdAt + "|" + id).getBytes(StandardCharsets.UTF_8));
    }

    private static Cursor decodeCursor(String encoded) {
        try {
            String[] parts = new String(Base64.getUrlDecoder().decode(encoded), StandardCharsets.UTF_8).split("\\|", 2);
            return new Cursor(Instant.parse(parts[0]), UUID.fromString(parts[1]));
        } catch (RuntimeException exception) { throw badRequest("Invalid transaction cursor"); }
    }

    private static String csv(String value) {
        String safe = value == null ? "" : value;
        if (!safe.isEmpty() && "=+-@\t\r".indexOf(safe.charAt(0)) >= 0) safe = "'" + safe;
        return "\"" + safe.replace("\"", "\"\"") + "\"";
    }

    private static ResponseStatusException badRequest(String detail) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, detail); }
    private static ResponseStatusException notFound(String detail) { return new ResponseStatusException(HttpStatus.NOT_FOUND, detail); }

    private record DateRange(Instant from, Instant to) { }
    private record Cursor(Instant createdAt, UUID id) { }

    public record TransactionFilter(String cursor, int limit, String status, String direction,
                                    Instant from, Instant to, BigDecimal minAmount,
                                    BigDecimal maxAmount, String search, String sort) {
        public TransactionFilter withoutCursor() {
            return new TransactionFilter(null, MAX_EXPORT_ROWS + 1, status, direction, from, to, minAmount, maxAmount, search, sort);
        }
    }

    private record BucketDefinition(String step) {
        static BucketDefinition of(String bucket) {
            return switch (bucket == null ? "" : bucket) {
                case "day" -> new BucketDefinition("1 day");
                case "week" -> new BucketDefinition("1 week");
                case "month" -> new BucketDefinition("1 month");
                default -> throw badRequest("bucket must be day, week or month");
            };
        }
    }
}
