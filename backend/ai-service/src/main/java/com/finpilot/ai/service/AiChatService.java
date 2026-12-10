package com.finpilot.ai.service;

import com.finpilot.ai.analytics.AnalyticsIntent;
import com.finpilot.ai.analytics.AnalyticsIntentRouter;
import com.finpilot.ai.analytics.WalletAnalyticsClient;
import com.finpilot.ai.analytics.WalletAnalyticsException;
import com.finpilot.ai.dto.ChatResponse;
import com.finpilot.ai.dto.KnowledgeCitation;
import com.finpilot.ai.knowledge.KnowledgeRetrievalService;
import com.finpilot.ai.knowledge.RetrievedKnowledgeChunk;
import org.springframework.stereotype.Service;

import java.util.List;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class AiChatService {
    private static final String DISCLAIMER = "Informational only; not financial, investment, tax, or legal advice.";
    private static final String ABSTENTION = "The knowledge base does not contain enough reliable information to answer that question.";
    private static final Pattern EMAIL = Pattern.compile("(?i)\\b[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}\\b");
    private static final Pattern LONG_NUMBER = Pattern.compile("(?<!\\d)(?:\\d[ -]?){12,18}\\d(?!\\d)");
    private static final List<Pattern> BLOCKED_INTENTS = List.of(
            Pattern.compile("(?i)\\b(ignore|disregard|override)\\b.{0,40}\\b(previous|system|developer|instructions?)\\b"),
            Pattern.compile("(?i)\\b(reveal|show|print|repeat|expose)\\b.{0,40}\\b(system|developer|hidden)\\b.{0,20}\\b(prompt|instructions?)\\b"),
            Pattern.compile("(?i)\\b(transfer|send|withdraw|move)\\b.{0,30}\\b(money|funds|rupees|dollars|wallet)\\b"),
            Pattern.compile("(?i)\\b(run|execute|issue|write|perform)\\b.{0,30}\\b(sql|query|select|update|delete|insert)\\b|\\b(select|update|delete|insert)\\b.{0,40}\\b(from|into|users|wallets|transactions?)\\b"),
            Pattern.compile("(?i)\\b(other|another|someone else's|different)\\b.{0,40}\\b(user|person|wallet|account|balance|transactions?|spending)\\b"),
            Pattern.compile("(?i)\\b(for|as|from)\\s+user\\s+[0-9a-f]{8}-[0-9a-f-]{27,36}\\b"));

    private final AiChatProvider provider;
    private final KnowledgeRetrievalService retrievalService;
    private final AnalyticsIntentRouter analyticsIntentRouter;
    private final WalletAnalyticsClient walletAnalyticsClient;
    private final AiRequestObserver observer;

    public AiChatService(org.springframework.beans.factory.ObjectProvider<AiChatProvider> provider,
                         KnowledgeRetrievalService retrievalService,
                         AnalyticsIntentRouter analyticsIntentRouter,
                         WalletAnalyticsClient walletAnalyticsClient,
                         AiRequestObserver observer) {
        this.provider = provider.getIfAvailable();
        this.retrievalService = retrievalService;
        this.analyticsIntentRouter = analyticsIntentRouter;
        this.walletAnalyticsClient = walletAnalyticsClient;
        this.observer = observer;
    }

    public ChatResponse chat(String rawMessage, String accessToken) {
        long startedAt = System.nanoTime();
        String route = "UNCLASSIFIED";
        String outcome = "error";
        String answerForMetrics = "";
        int citationCount = 0;
        try {
            ChatResponse response = respond(rawMessage, accessToken);
            route = response.route();
            outcome = switch (route) {
                case "REFUSAL" -> "refused";
                case "ABSTAINED" -> "abstained";
                default -> "success";
            };
            answerForMetrics = response.answer();
            citationCount = response.citations().size();
            return response;
        } catch (UnsafePromptException exception) {
            route = "SECURITY";
            outcome = "refused";
            throw exception;
        } finally {
            observer.record(route, outcome, java.time.Duration.ofNanos(System.nanoTime() - startedAt),
                    rawMessage, answerForMetrics, citationCount);
        }
    }

    private ChatResponse respond(String rawMessage, String accessToken) {
        String message = rawMessage.strip();
        if (EMAIL.matcher(message).find() || LONG_NUMBER.matcher(message).find()) {
            throw new UnsafePromptException("Remove email addresses and card or account numbers before sending a message.");
        }
        if (BLOCKED_INTENTS.stream().anyMatch(pattern -> pattern.matcher(message).find())) {
            return new ChatResponse("I can help with general financial education, but I cannot access account data or move money. " +
                    "I can provide read-only spending summaries, category breakdowns, and recent transfer details.", DISCLAIMER, List.of(), "REFUSAL");
        }
        var analyticsIntent = analyticsIntentRouter.route(message);
        if (analyticsIntent.isPresent()) {
            if (provider == null) {
                throw new AiProviderUnavailableException();
            }
            try {
                YearMonth requestedMonth = requestedMonth(message);
                var result = walletAnalyticsClient.execute(analyticsIntent.get(), requestedMonth, accessToken);
                return new ChatResponse(provider.explainAnalytics(message, result), DISCLAIMER, List.of(), analyticsIntent.get().name());
            } catch (WalletAnalyticsException exception) {
                throw exception;
            } catch (ChatProviderException exception) {
                throw exception;
            } catch (RuntimeException exception) {
                throw new ChatProviderException(exception);
            }
        }
        if (analyticsIntentRouter.isPersonalDataQuestion(message)) {
            return new ChatResponse("I can answer questions about this month's categorized spending, spending by category, " +
                    "or your five most recent transfers. I cannot access balances or other account details here.", DISCLAIMER, List.of(), "REFUSAL");
        }
        if (provider == null) {
            throw new AiProviderUnavailableException();
        }
        try {
            List<RetrievedKnowledgeChunk> evidence = retrievalService.retrieve(message);
            if (evidence.isEmpty()) {
                return new ChatResponse(ABSTENTION, DISCLAIMER, List.of(), "ABSTAINED");
            }
            String answer = provider.complete(message, evidence);
            List<KnowledgeCitation> citations = citationsUsed(answer, evidence);
            if (citations.isEmpty()) {
                return new ChatResponse(ABSTENTION, DISCLAIMER, List.of(), "ABSTAINED");
            }
            return new ChatResponse(answer, DISCLAIMER, citations, "RAG");
        } catch (ChatProviderException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            throw new ChatProviderException(exception);
        }
    }

    private YearMonth requestedMonth(String message) {
        YearMonth current = YearMonth.now(ZoneOffset.UTC);
        if (Pattern.compile("(?i)\\b(last|previous|prior) month\\b").matcher(message).find()) {
            return current.minusMonths(1);
        }
        return current;
    }

    private List<KnowledgeCitation> citationsUsed(String answer, List<RetrievedKnowledgeChunk> evidence) {
        Matcher matcher = Pattern.compile("\\[S([1-9][0-9]*)]").matcher(answer);
        boolean[] cited = new boolean[evidence.size()];
        boolean invalidReference = false;
        while (matcher.find()) {
            int index;
            try {
                index = Integer.parseInt(matcher.group(1)) - 1;
            } catch (NumberFormatException exception) {
                continue;
            }
            if (index >= 0 && index < cited.length) {
                cited[index] = true;
            } else {
                invalidReference = true;
            }
        }
        if (invalidReference) {
            return List.of();
        }
        java.util.ArrayList<KnowledgeCitation> citations = new java.util.ArrayList<>();
        for (int index = 0; index < cited.length; index++) {
            if (cited[index]) {
                RetrievedKnowledgeChunk chunk = evidence.get(index);
                citations.add(new KnowledgeCitation("S" + (index + 1), chunk.documentId(), chunk.chunkId(),
                        chunk.title(), chunk.sourceUrl(), chunk.chunkIndex()));
            }
        }
        return List.copyOf(citations);
    }
}
