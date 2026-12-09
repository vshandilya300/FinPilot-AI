package com.finpilot.wallet.service;

import com.finpilot.wallet.dto.CreateTransferRequest;
import com.finpilot.wallet.dto.TransferResponse;
import com.finpilot.wallet.dto.FundingRequest;
import com.finpilot.wallet.dto.PaymentOperationResponse;
import com.finpilot.wallet.dto.SavedRecipientRequest;
import com.finpilot.wallet.dto.SavingsGoalRequest;
import com.finpilot.wallet.dto.CategoryRequest;
import com.finpilot.wallet.dto.BudgetRequest;
import com.finpilot.wallet.dto.ReconciliationReport;
import com.finpilot.wallet.events.PaymentOperationEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;
import java.util.UUID;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.time.LocalDate;
import java.time.Duration;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = {
        "app.jwt.secret=day-15-integration-test-secret-at-least-32-bytes",
        "app.jwt.issuer=finpilot-identity",
        "app.outbox.publisher.enabled=false",
        "app.kafka.topic-provisioning.enabled=false",
        "app.cache.redis.enabled=false",
        "app.payments.simulator.funding-outcome=timeout",
        "app.payments.simulator.payout-outcome=timeout",
        "app.payments.simulator.delay=50ms",
        "app.payments.simulator.enabled=false"
})
class TransferConcurrencyIntegrationTest {

    private static final String POSTGRES_IMAGE = "pgvector/pgvector:pg16";
    private static final UUID SENDER_USER = UUID.fromString("10000000-0000-4000-8000-000000000001");
    private static final UUID RECIPIENT_ONE_USER = UUID.fromString("10000000-0000-4000-8000-000000000002");
    private static final UUID RECIPIENT_TWO_USER = UUID.fromString("10000000-0000-4000-8000-000000000003");
    private static final UUID SENDER_WALLET = UUID.fromString("20000000-0000-4000-8000-000000000001");
    private static final UUID RECIPIENT_ONE_WALLET = UUID.fromString("20000000-0000-4000-8000-000000000002");
    private static final UUID RECIPIENT_TWO_WALLET = UUID.fromString("20000000-0000-4000-8000-000000000003");

    @Container
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(POSTGRES_IMAGE)
            .withDatabaseName("finpilot_wallet")
            .withUsername("finpilot")
            .withPassword("test-password")
            .withStartupTimeout(Duration.ofMinutes(2));

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransferService transfers;
    @Autowired private PaymentOperationService payments;
    @Autowired private PortfolioService portfolio;
    @Autowired private SavedRecipientService savedRecipients;
    @Autowired private SavingsGoalService goals;
    @Autowired private LedgerReconciliationService reconciliation;
    @Autowired private PaymentOperationEventConsumer paymentEventConsumer;
    @Autowired private TransferNotificationConsumer transferNotificationConsumer;
    @Autowired private ObjectMapper objectMapper;

    @BeforeEach
    void seedWallets() {
        jdbc.update("delete from transfer_categories");
        jdbc.update("delete from budgets");
        jdbc.update("delete from categories where owner_user_id is not null");
        jdbc.update("delete from savings_goal_events");
        jdbc.update("delete from savings_goals");
        jdbc.update("delete from payment_operation_event_inbox");
        jdbc.update("delete from notifications");
        jdbc.update("delete from notification_inbox");
        jdbc.update("delete from saved_recipients");
        jdbc.update("delete from wallet_holds");
        jdbc.update("delete from payment_journal_entries");
        jdbc.update("delete from payment_operations");
        jdbc.update("delete from ledger_entries");
        jdbc.update("delete from outbox_events");
        jdbc.update("delete from transfers");
        jdbc.update("delete from wallets");
        jdbc.update("delete from users");
        insertUser(SENDER_USER, "sender");
        insertUser(RECIPIENT_ONE_USER, "recipient-one");
        insertUser(RECIPIENT_TWO_USER, "recipient-two");
        insertWallet(SENDER_WALLET, SENDER_USER, 100);
        insertWallet(RECIPIENT_ONE_WALLET, RECIPIENT_ONE_USER, 0);
        insertWallet(RECIPIENT_TWO_WALLET, RECIPIENT_TWO_USER, 0);
    }

    @AfterEach
    void cleanRows() {
        jdbc.update("delete from transfer_categories");
        jdbc.update("delete from budgets");
        jdbc.update("delete from categories where owner_user_id is not null");
        jdbc.update("delete from savings_goal_events");
        jdbc.update("delete from savings_goals");
        jdbc.update("delete from payment_operation_event_inbox");
        jdbc.update("delete from notifications");
        jdbc.update("delete from notification_inbox");
        jdbc.update("delete from saved_recipients");
        jdbc.update("delete from wallet_holds");
        jdbc.update("delete from payment_journal_entries");
        jdbc.update("delete from payment_operations");
        jdbc.update("delete from ledger_entries");
        jdbc.update("delete from outbox_events");
        jdbc.update("delete from transfers");
        jdbc.update("delete from wallets");
        jdbc.update("delete from users");
    }

    @Test
    void simultaneousTransfersCannotOverspendSender() throws Exception {
        List<Outcome> results = race(
                () -> transfers.transfer(SENDER_USER, new CreateTransferRequest(RECIPIENT_ONE_WALLET, 80), "race-one"),
                () -> transfers.transfer(SENDER_USER, new CreateTransferRequest(RECIPIENT_TWO_WALLET, 80), "race-two"));

        assertThat(results).filteredOn(Outcome::succeeded).hasSize(1);
        assertThat(results).filteredOn(result -> !result.succeeded())
                .singleElement().satisfies(result -> assertThat(result.failure()).isInstanceOf(ResponseStatusException.class));
        assertThat(balance(SENDER_WALLET)).isEqualTo(20);
        assertThat(balance(RECIPIENT_ONE_WALLET) + balance(RECIPIENT_TWO_WALLET)).isEqualTo(80);
        assertThat(count("transfers")).isEqualTo(1);
        assertThat(count("ledger_entries")).isEqualTo(2);
        assertThat(count("outbox_events")).isEqualTo(1);
    }

    @Test
    void twentyConcurrentTransfersCannotOverspendSender() throws Exception {
        CountDownLatch ready = new CountDownLatch(20);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(20);
        try {
            List<Future<Outcome>> futures = java.util.stream.IntStream.range(0, 20).mapToObj(index -> executor.submit(() -> {
                ready.countDown(); start.await();
                try {
                    UUID destination = index % 2 == 0 ? RECIPIENT_ONE_WALLET : RECIPIENT_TWO_WALLET;
                    return new Outcome(transfers.transfer(SENDER_USER, new CreateTransferRequest(destination, 10), "twenty-" + index), null);
                } catch (Throwable failure) { return new Outcome(null, failure); }
            })).toList();
            ready.await(); start.countDown();
            List<Outcome> results = futures.stream().map(future -> {
                try { return future.get(); } catch (Exception exception) { throw new RuntimeException(exception); }
            }).toList();
            assertThat(results).filteredOn(Outcome::succeeded).hasSize(10);
            assertThat(balance(SENDER_WALLET)).isZero();
            assertThat(balance(RECIPIENT_ONE_WALLET) + balance(RECIPIENT_TWO_WALLET)).isEqualTo(100);
            assertThat(count("ledger_entries")).isEqualTo(20);
            assertThat(count("outbox_events")).isEqualTo(10);
        } finally { executor.shutdownNow(); }
    }

    @Test
    void simultaneousIdenticalRetriesReturnSameTransferAndApplyOnce() throws Exception {
        List<Outcome> results = race(
                () -> transfers.transfer(SENDER_USER, new CreateTransferRequest(RECIPIENT_ONE_WALLET, 40), "same-key"),
                () -> transfers.transfer(SENDER_USER, new CreateTransferRequest(RECIPIENT_ONE_WALLET, 40), "same-key"));

        assertThat(results).allSatisfy(result -> assertThat(result.succeeded()).isTrue());
        assertThat(results).extracting(Outcome::response).extracting(TransferResponse::id).containsOnly(results.getFirst().response().id());
        assertThat(balance(SENDER_WALLET)).isEqualTo(60);
        assertThat(balance(RECIPIENT_ONE_WALLET)).isEqualTo(40);
        assertThat(count("transfers")).isEqualTo(1);
        assertThat(count("ledger_entries")).isEqualTo(2);
        assertThat(count("outbox_events")).isEqualTo(1);
    }

    @Test
    void transferEventReplayIsDeduplicatedByInbox() throws Exception {
        var transfer = transfers.transfer(SENDER_USER,
                new CreateTransferRequest(RECIPIENT_ONE_WALLET, 25), "notification-replay");
        String payload = jdbc.queryForObject("select payload::text from outbox_events where aggregate_id=?", String.class, transfer.id());

        transferNotificationConsumer.consume(payload);
        transferNotificationConsumer.consume(payload);

        assertThat(jdbc.queryForObject("select count(*) from notification_inbox", Long.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from notifications", Long.class)).isEqualTo(2);
    }

    @Test
    void reusedKeyWithDifferentPayloadIsRejectedWithoutSecondWrite() {
        TransferResponse original = transfers.transfer(SENDER_USER,
                new CreateTransferRequest(RECIPIENT_ONE_WALLET, 40), "payload-key");

        assertThatThrownBy(() -> transfers.transfer(SENDER_USER,
                new CreateTransferRequest(RECIPIENT_ONE_WALLET, 41), "payload-key"))
                .isInstanceOf(ResponseStatusException.class);

        assertThat(transfers.transfer(SENDER_USER,
                new CreateTransferRequest(RECIPIENT_ONE_WALLET, 40), "payload-key").id()).isEqualTo(original.id());
        assertThat(balance(SENDER_WALLET)).isEqualTo(60);
        assertThat(count("transfers")).isEqualTo(1);
    }

    @Test
    void fundingRequestIsIdempotentAndPostsBalancedJournalOnce() throws Exception {
        PaymentOperationResponse pending = payments.requestFunding(SENDER_USER, new FundingRequest(2_500, "USD"), "fund-once");
        PaymentOperationResponse retry = payments.requestFunding(SENDER_USER, new FundingRequest(2_500, "USD"), "fund-once");
        assertThat(pending.id()).isEqualTo(retry.id());
        assertThat(pending.status()).isEqualTo("PENDING");
        assertThat(balance(SENDER_WALLET)).isEqualTo(100);

        payments.applyFundingResult(pending.id(), false);
        payments.applyFundingResult(pending.id(), false);

        assertThat(balance(SENDER_WALLET)).isEqualTo(2_600);
        assertThat(jdbc.queryForObject("select status from payment_operations where id=?", String.class, pending.id())).isEqualTo("POSTED");
        assertThat(jdbc.queryForObject("select count(*) from payment_journal_entries where operation_id=?", Long.class, pending.id())).isEqualTo(2);
        assertThat(jdbc.queryForObject("select sum(delta_minor) from payment_journal_entries where operation_id=?", Long.class, pending.id())).isZero();
        assertThat(count("outbox_events")).isEqualTo(1);
        String payload = jdbc.queryForObject("select payload::text from outbox_events where aggregate_id=?", String.class, pending.id());
        var paymentEvent = objectMapper.readValue(payload, PaymentOperationEvent.class);
        assertThat(paymentEvent.eventId()).isNotNull();
        assertThat(paymentEvent.status()).isEqualTo("POSTED");
        assertThat(paymentEvent.eventType()).isEqualTo(PaymentOperationEvent.COMPLETED);
        paymentEventConsumer.consume(payload);
        paymentEventConsumer.consume(payload);
        assertThat(jdbc.queryForObject("select count(*) from payment_operation_event_inbox where operation_id=?", Long.class, pending.id())).isEqualTo(1);
    }

    @Test
    void withdrawalReservesFundsAndFailureReleasesExactlyOnce() {
        PaymentOperationResponse held = payments.requestWithdrawal(SENDER_USER, new FundingRequest(80, "USD"), "withdraw-once");
        assertThat(held.status()).isEqualTo("HELD");
        assertThat(payments.walletFunds(SENDER_USER).reservedMinor()).isEqualTo(80);
        assertThat(payments.walletFunds(SENDER_USER).availableMinor()).isEqualTo(20);
        assertThatThrownBy(() -> payments.requestWithdrawal(SENDER_USER, new FundingRequest(21, "USD"), "withdraw-too-much"))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class);

        PaymentOperationResponse failed = payments.applyProviderResult(held.id(), "failure");
        payments.applyProviderResult(held.id(), "failure");

        assertThat(failed.status()).isEqualTo("FAILED");
        assertThat(payments.walletFunds(SENDER_USER).reservedMinor()).isZero();
        assertThat(payments.walletFunds(SENDER_USER).availableMinor()).isEqualTo(100);
        assertThat(count("payment_journal_entries")).isZero();
    }

    @Test
    void successfulWithdrawalSettlesHoldAndTimeoutCanBeCancelled() {
        PaymentOperationResponse settledRequest = payments.requestWithdrawal(SENDER_USER, new FundingRequest(30, "USD"), "withdraw-settle");
        PaymentOperationResponse settled = payments.applyProviderResult(settledRequest.id(), "success");
        payments.applyProviderResult(settledRequest.id(), "success");
        assertThat(settled.status()).isEqualTo("SETTLED");
        assertThat(balance(SENDER_WALLET)).isEqualTo(70);
        assertThat(jdbc.queryForObject("select sum(delta_minor) from payment_journal_entries where operation_id=?", Long.class, settled.id())).isZero();

        PaymentOperationResponse pending = payments.requestWithdrawal(SENDER_USER, new FundingRequest(20, "USD"), "withdraw-review");
        assertThat(payments.applyProviderResult(pending.id(), "timeout").status()).isEqualTo("PENDING_REVIEW");
        assertThat(payments.walletFunds(SENDER_USER).reservedMinor()).isEqualTo(20);
        assertThat(payments.cancelWithdrawal(SENDER_USER, pending.id()).status()).isEqualTo("CANCELLED");
        assertThat(payments.walletFunds(SENDER_USER).reservedMinor()).isZero();
    }

    @Test
    void analyticsUseTransferLedgerAndPostedPaymentJournal() {
        PaymentOperationResponse funding = payments.requestFunding(RECIPIENT_ONE_USER, new FundingRequest(2_500, "USD"), "analytics-fund");
        payments.applyProviderResult(funding.id(), "success");
        transfers.transfer(SENDER_USER, new CreateTransferRequest(RECIPIENT_ONE_WALLET, 40), "analytics-transfer");
        java.time.Instant from = java.time.Instant.now().minus(Duration.ofDays(1));
        java.time.Instant to = java.time.Instant.now().plus(Duration.ofDays(1));

        var summary = portfolio.summary(RECIPIENT_ONE_USER, from, to);
        var cashflow = portfolio.cashflow(RECIPIENT_ONE_USER, from, to, "day");
        var balanceHistory = portfolio.balanceHistory(RECIPIENT_ONE_USER, from, to, "day");
        var volume = portfolio.volume(RECIPIENT_ONE_USER, from, to, "day");

        assertThat(summary.currentBalance()).isEqualByComparingTo("25.40");
        assertThat(summary.received()).isEqualByComparingTo("0.40");
        assertThat(summary.funded()).isEqualByComparingTo("25.00");
        assertThat(summary.netFlow()).isEqualByComparingTo("25.40");
        assertThat(cashflow.points()).anySatisfy(point -> assertThat(point.inflow()).isEqualByComparingTo("25.40"));
        assertThat(balanceHistory.points().getLast().balance()).isEqualByComparingTo("25.40");
        assertThat(volume.points()).anySatisfy(point -> {
            assertThat(point.incoming()).isEqualTo(1);
            assertThat(point.funding()).isEqualTo(1);
        });
    }

    @Test
    void savedRecipientsAreOwnerScopedAndReceiptsAreClearlyDemoOnly() {
        var saved = savedRecipients.save(SENDER_USER, new SavedRecipientRequest(RECIPIENT_ONE_WALLET, "Maya"));
        transfers.transfer(SENDER_USER, new CreateTransferRequest(RECIPIENT_ONE_WALLET, 20), "recipient-receipt");
        var page = portfolio.transactions(SENDER_USER,
                new PortfolioService.TransactionFilter(null, 20, null, null, null, null, null, null, null, "NEWEST"));

        assertThat(savedRecipients.list(SENDER_USER)).contains(saved);
        assertThat(savedRecipients.list(RECIPIENT_ONE_USER)).isEmpty();
        assertThat(page.items().getFirst().counterpartyLabel()).isEqualTo("Maya");
        assertThat(portfolio.receipt(SENDER_USER, page.items().getFirst().id()))
                .contains("SIMULATED / NOT A BANK RECEIPT", "Reference:", "Maya");
        assertThatThrownBy(() -> savedRecipients.remove(RECIPIENT_ONE_USER, saved.id()))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
        savedRecipients.remove(SENDER_USER, saved.id());
        assertThat(savedRecipients.list(SENDER_USER)).isEmpty();
    }

    @Test
    void savingsGoalEarmarksFundsWithoutChangingWalletTotal() {
        var dueDate = LocalDate.now().plusDays(30);
        var goal = goals.create(SENDER_USER, new SavingsGoalRequest("Rainy day", 80, "USD", dueDate));
        assertThat(goal.targetDate()).isEqualTo(dueDate);
        var contributed = goals.contribute(SENDER_USER, goal.id(), 30, "goal-add-1");
        var replay = goals.contribute(SENDER_USER, goal.id(), 30, "goal-add-1");

        assertThat(contributed.allocatedMinor()).isEqualTo(30);
        assertThat(replay.allocatedMinor()).isEqualTo(30);
        assertThat(balance(SENDER_WALLET)).isEqualTo(100);
        assertThat(payments.walletFunds(SENDER_USER).reservedMinor()).isEqualTo(30);
        assertThat(payments.walletFunds(SENDER_USER).availableMinor()).isEqualTo(70);
        assertThatThrownBy(() -> transfers.transfer(SENDER_USER, new CreateTransferRequest(RECIPIENT_ONE_WALLET, 71), "over-goal-available"))
                .isInstanceOf(ResponseStatusException.class);

        var released = goals.release(SENDER_USER, goal.id(), 10, "goal-release-1");
        assertThat(released.allocatedMinor()).isEqualTo(20);
        assertThat(balance(SENDER_WALLET)).isEqualTo(100);
        assertThat(payments.walletFunds(SENDER_USER).availableMinor()).isEqualTo(80);
        assertThatThrownBy(() -> goals.contribute(RECIPIENT_ONE_USER, goal.id(), 1, "wrong-goal-owner"))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void categoryTagFeedsMonthlyBudgetAndDeterministicThreshold() {
        var category = portfolio.createCategory(SENDER_USER,
                new CategoryRequest("Dining out", "#AABBCC", "EXPENSE"));
        var transfer = transfers.transfer(SENDER_USER,
                new CreateTransferRequest(RECIPIENT_ONE_WALLET, 75), "categorized-spend");
        portfolio.assignCategory(SENDER_USER, transfer.id(), category.id());
        portfolio.assignCategory(SENDER_USER, transfer.id(), category.id());

        var result = portfolio.saveBudget(SENDER_USER,
                new BudgetRequest(category.id(), YearMonth.now().toString(), new BigDecimal("0.50")));

        assertThat(result).singleElement().satisfies(budget -> {
            assertThat(budget.spent()).isEqualByComparingTo("0.75");
            assertThat(budget.percentUsed()).isEqualByComparingTo("150.00");
            assertThat(budget.status()).isEqualTo("EXCEEDED");
        });
        assertThat(portfolio.categories(SENDER_USER, YearMonth.now()).categories())
                .anySatisfy(item -> assertThat(item.spending()).isEqualByComparingTo("0.75"));
        assertThat(portfolio.deleteBudget(SENDER_USER, category.id(), YearMonth.now())).isEmpty();
    }

    @Test
    void reconciliationDetectsProjectionDriftWithoutRepairingIt() {
        ReconciliationReport clean = reconciliation.reconcile();
        assertThat(clean.walletProjectionDrifts()).isZero();
        jdbc.update("update wallets set balance_minor=balance_minor-1 where id=?", SENDER_WALLET);

        ReconciliationReport report = reconciliation.reconcile();

        assertThat(report.driftedWalletIds()).containsExactly(SENDER_WALLET);
        assertThat(balance(SENDER_WALLET)).isEqualTo(99);
    }

    private List<Outcome> race(Callable<TransferResponse> first, Callable<TransferResponse> second) throws Exception {
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<Outcome> firstFuture = executor.submit(runWhenReleased(first, ready, start));
            Future<Outcome> secondFuture = executor.submit(runWhenReleased(second, ready, start));
            ready.await();
            start.countDown();
            return List.of(firstFuture.get(), secondFuture.get());
        } finally {
            executor.shutdownNow();
        }
    }

    private static Callable<Outcome> runWhenReleased(Callable<TransferResponse> action,
                                                      CountDownLatch ready, CountDownLatch start) {
        return () -> {
            ready.countDown();
            start.await();
            try {
                return new Outcome(action.call(), null);
            } catch (ExecutionException exception) {
                return new Outcome(null, exception.getCause());
            } catch (Throwable exception) {
                return new Outcome(null, exception);
            }
        };
    }

    private void insertUser(UUID id, String suffix) {
        jdbc.update("insert into users (id, email, full_name, password_hash, status) values (?, ?, ?, ?, 'ACTIVE')",
                id, suffix + "@day15.test", suffix, "unused-test-hash");
    }

    private void insertWallet(UUID id, UUID userId, long balance) {
        jdbc.update("insert into wallets (id, user_id, currency, balance_minor, opening_balance_minor, version) values (?, ?, 'USD', ?, ?, 0)",
                id, userId, balance, balance);
    }

    private long balance(UUID walletId) {
        return jdbc.queryForObject("select balance_minor from wallets where id = ?", Long.class, walletId);
    }

    private long count(String table) {
        return jdbc.queryForObject("select count(*) from " + table, Long.class);
    }

    private record Outcome(TransferResponse response, Throwable failure) {
        boolean succeeded() {
            return response != null;
        }
    }
}
