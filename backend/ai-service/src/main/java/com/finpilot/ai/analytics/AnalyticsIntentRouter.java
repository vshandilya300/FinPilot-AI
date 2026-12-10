package com.finpilot.ai.analytics;

import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.regex.Pattern;

@Component
public class AnalyticsIntentRouter {
    private static final Pattern CATEGORY = Pattern.compile("(?i)\\b(category|categories|breakdown|where.*spend)\\b");
    private static final Pattern RECENT = Pattern.compile("(?i)\\b(recent|latest|last|history)\\b.{0,30}\\b(transfers?|transactions?)\\b|\\b(transfers?|transactions?)\\b.{0,30}\\b(recent|latest|last|history)\\b");
    private static final Pattern SPEND = Pattern.compile("(?i)\\b(spend|spent|spending|expenses?)\\b");
    private static final Pattern BALANCE = Pattern.compile("(?i)\\b(balance|wallet|available funds)\\b");
    private static final Pattern BUDGET = Pattern.compile("(?i)\\b(budgets?|budget insights?)\\b");
    private static final Pattern PERSONAL_DATA = Pattern.compile("(?i)\\b(my|mine|our|ours|i|we)\\b.{0,50}\\b(balance|wallet|transactions?|transfers?|spend|spent|spending|expenses?|categories|budgets?|insights?)\\b|\\b(balance|wallet|transactions?|transfers?|spend|spent|spending|expenses?|categories|budgets?|insights?)\\b.{0,50}\\b(my|mine|our|ours)\\b");
    private static final Pattern PERIOD_OR_ACTION_CUE = Pattern.compile("(?i)\\b(how much|show|list|breakdown|this month|last month|previous month|current month)\\b");
    private static final Pattern UNSUPPORTED_PERIOD = Pattern.compile("(?i)\\b(yesterday|today|this week|last week|past week|this year|last year|past \\d+ days?|\\d{4}-\\d{2}-\\d{2})\\b|\\b(in|during|for)\\s+(january|february|march|april|may|june|july|august|september|october|november|december)(?:\\s+\\d{4})?\\b");

    public Optional<AnalyticsIntent> route(String message) {
        if (UNSUPPORTED_PERIOD.matcher(message).find()) {
            return Optional.empty();
        }
        boolean personal = isPersonalDataQuestion(message);
        boolean actionCue = PERIOD_OR_ACTION_CUE.matcher(message).find();
        if (CATEGORY.matcher(message).find() && (personal || actionCue)) {
            return Optional.of(AnalyticsIntent.CATEGORY_SUMMARY);
        }
        if (RECENT.matcher(message).find() && (personal || actionCue)) {
            return Optional.of(AnalyticsIntent.RECENT_TRANSFERS);
        }
        if (BALANCE.matcher(message).find() && personal) {
            return Optional.of(AnalyticsIntent.WALLET_BALANCE);
        }
        if (BUDGET.matcher(message).find() && (personal || actionCue)) {
            return Optional.of(AnalyticsIntent.BUDGET_SUMMARY);
        }
        if (SPEND.matcher(message).find() && (personal || actionCue)) {
            return Optional.of(AnalyticsIntent.MONTHLY_SPEND);
        }
        return Optional.empty();
    }

    public boolean isPersonalDataQuestion(String message) {
        return PERSONAL_DATA.matcher(message).find();
    }
}
