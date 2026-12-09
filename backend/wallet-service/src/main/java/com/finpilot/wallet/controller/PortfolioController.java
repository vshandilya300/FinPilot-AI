package com.finpilot.wallet.controller;

import com.finpilot.wallet.dto.BudgetRequest;
import com.finpilot.wallet.dto.CategoryRequest;
import com.finpilot.wallet.dto.NotificationPreferenceRequest;
import com.finpilot.wallet.dto.SavingsGoalRequest;
import com.finpilot.wallet.dto.GoalAmountRequest;
import com.finpilot.wallet.dto.SavingsGoalResponse;
import com.finpilot.wallet.dto.PortfolioResponse;
import com.finpilot.wallet.service.PortfolioService;
import com.finpilot.wallet.service.SavingsGoalService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.YearMonth;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@SecurityRequirement(name = "bearerAuth")
public class PortfolioController {
    private final PortfolioService service;
    private final SavingsGoalService savingsGoals;

    public PortfolioController(PortfolioService service, SavingsGoalService savingsGoals) { this.service = service; this.savingsGoals = savingsGoals; }

    @GetMapping("/goals")
    public java.util.List<SavingsGoalResponse> goals(@AuthenticationPrincipal Jwt jwt) {
        return savingsGoals.list(user(jwt));
    }

    @PostMapping("/goals")
    @ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    public SavingsGoalResponse createGoal(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody SavingsGoalRequest request) {
        return savingsGoals.create(user(jwt), request);
    }

    @PostMapping("/goals/{id}/contributions")
    public SavingsGoalResponse contribute(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
            @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody GoalAmountRequest request) {
        return savingsGoals.contribute(user(jwt), id, request.amountMinor(), key);
    }

    @PostMapping("/goals/{id}/releases")
    public SavingsGoalResponse release(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
            @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody GoalAmountRequest request) {
        return savingsGoals.release(user(jwt), id, request.amountMinor(), key);
    }

    @GetMapping("/analytics/summary")
    public PortfolioResponse.AnalyticsSummary summary(@AuthenticationPrincipal Jwt jwt,
            @RequestParam Instant from, @RequestParam Instant to) {
        return service.summary(user(jwt), from, to);
    }

    @GetMapping("/analytics/cashflow")
    public PortfolioResponse.Cashflow cashflow(@AuthenticationPrincipal Jwt jwt,
            @RequestParam Instant from, @RequestParam Instant to, @RequestParam(defaultValue = "day") String bucket) {
        return service.cashflow(user(jwt), from, to, bucket);
    }

    @GetMapping("/analytics/balance-history")
    public PortfolioResponse.BalanceHistory balanceHistory(@AuthenticationPrincipal Jwt jwt,
            @RequestParam Instant from, @RequestParam Instant to, @RequestParam(defaultValue = "day") String bucket) {
        return service.balanceHistory(user(jwt), from, to, bucket);
    }

    @GetMapping("/analytics/volume")
    public PortfolioResponse.TransactionVolume volume(@AuthenticationPrincipal Jwt jwt,
            @RequestParam Instant from, @RequestParam Instant to, @RequestParam(defaultValue = "day") String bucket) {
        return service.volume(user(jwt), from, to, bucket);
    }

    @GetMapping("/transactions")
    public PortfolioResponse.TransactionPage transactions(@AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "20") int limit,
            @RequestParam(required = false) String status, @RequestParam(required = false) String direction,
            @RequestParam(required = false) Instant from, @RequestParam(required = false) Instant to,
            @RequestParam(required = false) BigDecimal minAmount, @RequestParam(required = false) BigDecimal maxAmount,
            @RequestParam(required = false) String search, @RequestParam(defaultValue = "NEWEST") String sort) {
        return service.transactions(user(jwt), new PortfolioService.TransactionFilter(cursor, limit, status, direction,
                from, to, minAmount, maxAmount, search, sort));
    }

    @GetMapping("/transactions/{id}")
    public PortfolioResponse.TransactionDetail detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return service.transaction(user(jwt), id);
    }

    @GetMapping(value = "/transactions/{id}/receipt", produces = "text/plain;charset=UTF-8")
    public ResponseEntity<String> receipt(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        String receipt = service.receipt(user(jwt), id);
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION,
                "attachment; filename=finpilot-demo-receipt-" + id + ".txt").body(receipt);
    }

    @PostMapping("/transactions/{id}/reversal")
    @ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    public PortfolioResponse.Reversal reverse(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
            @RequestHeader("Idempotency-Key") String idempotencyKey) {
        return service.reverseTransaction(user(jwt), id, idempotencyKey);
    }

    @GetMapping(value = "/transactions/export", produces = "text/csv")
    public ResponseEntity<String> export(@AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) String status, @RequestParam(required = false) String direction,
            @RequestParam(required = false) Instant from, @RequestParam(required = false) Instant to,
            @RequestParam(required = false) BigDecimal minAmount, @RequestParam(required = false) BigDecimal maxAmount,
            @RequestParam(required = false) String search, @RequestParam(defaultValue = "NEWEST") String sort) {
        String csv = service.exportTransactions(user(jwt), new PortfolioService.TransactionFilter(null, 20, status,
                direction, from, to, minAmount, maxAmount, search, sort));
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=finpilot-transactions.csv").body(csv);
    }

    @GetMapping("/categories")
    public PortfolioResponse.CategoryBreakdown categories(@AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "") String month) {
        return service.categories(user(jwt), parseMonth(month));
    }

    @PostMapping("/categories")
    public PortfolioResponse.Category createCategory(@AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CategoryRequest request) {
        return service.createCategory(user(jwt), request);
    }

    @PutMapping("/transactions/{id}/category/{categoryId}")
    @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void assignCategory(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable UUID categoryId) {
        service.assignCategory(user(jwt), id, categoryId);
    }

    @DeleteMapping("/transactions/{id}/category")
    @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void clearCategory(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        service.clearCategory(user(jwt), id);
    }

    @GetMapping("/budgets")
    public java.util.List<PortfolioResponse.Budget> budgets(@AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "") String month) {
        return service.budgets(user(jwt), parseMonth(month));
    }

    @PutMapping("/budgets")
    public java.util.List<PortfolioResponse.Budget> saveBudget(@AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody BudgetRequest request) { return service.saveBudget(user(jwt), request); }

    @DeleteMapping("/budgets")
    public java.util.List<PortfolioResponse.Budget> deleteBudget(@AuthenticationPrincipal Jwt jwt,
            @RequestParam UUID categoryId, @RequestParam String month) {
        return service.deleteBudget(user(jwt), categoryId, parseMonth(month));
    }

    @GetMapping("/insights")
    public java.util.List<PortfolioResponse.Insight> insights(@AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "") String month) { return service.insights(user(jwt), parseMonth(month)); }

    @GetMapping("/notification-preferences")
    public PortfolioResponse.NotificationPreference notificationPreference(@AuthenticationPrincipal Jwt jwt) {
        return service.notificationPreference(user(jwt));
    }

    @PutMapping("/notification-preferences")
    public PortfolioResponse.NotificationPreference saveNotificationPreference(@AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody NotificationPreferenceRequest request) {
        return service.saveNotificationPreference(user(jwt), request);
    }

    @GetMapping("/notifications")
    public PortfolioResponse.Notifications notifications(@AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "20") int limit) { return service.notifications(user(jwt), limit); }

    @PostMapping("/notifications/read")
    @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void readNotifications(@AuthenticationPrincipal Jwt jwt) { service.markNotificationsRead(user(jwt)); }

    private static UUID user(Jwt jwt) { return UUID.fromString(jwt.getSubject()); }
    private static YearMonth parseMonth(String value) { return value == null || value.isBlank() ? YearMonth.now() : YearMonth.parse(value); }
}
