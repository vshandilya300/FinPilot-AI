package com.finpilot.ai.service;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
public class AiRequestObserver {
    private static final Logger log = LoggerFactory.getLogger(AiRequestObserver.class);
    private final MeterRegistry registry;
    private final double inputCostPerMillion;
    private final double outputCostPerMillion;

    public AiRequestObserver(MeterRegistry registry,
                             @Value("${app.ai.input-cost-per-million-usd:0}") double inputCostPerMillion,
                             @Value("${app.ai.output-cost-per-million-usd:0}") double outputCostPerMillion) {
        this.registry = registry;
        this.inputCostPerMillion = Math.max(0, inputCostPerMillion);
        this.outputCostPerMillion = Math.max(0, outputCostPerMillion);
    }

    public void record(String route, String outcome, Duration elapsed, String question, String answer, int citationCount) {
        String metricRoute = safeTag(route);
        String metricOutcome = safeTag(outcome);
        Counter.builder("finpilot.ai.requests").tag("route", metricRoute).tag("outcome", metricOutcome).register(registry).increment();
        Timer.builder("finpilot.ai.request.duration").tag("route", metricRoute).register(registry).record(elapsed);

        long inputTokens = approximateTokens(question);
        long outputTokens = approximateTokens(answer);
        registry.counter("finpilot.ai.estimated.tokens", "direction", "input").increment(inputTokens);
        registry.counter("finpilot.ai.estimated.tokens", "direction", "output").increment(outputTokens);
        double estimatedCost = inputTokens * inputCostPerMillion / 1_000_000d
                + outputTokens * outputCostPerMillion / 1_000_000d;
        registry.counter("finpilot.ai.estimated.cost.usd").increment(estimatedCost);
        registry.counter("finpilot.ai.citations").increment(citationCount);

        log.info("AI request completed request_id={} route={} outcome={} latency_ms={} estimated_input_tokens={} estimated_output_tokens={} estimated_cost_usd={} citations={}",
                MDC.get("requestId"), metricRoute, metricOutcome, elapsed.toMillis(), inputTokens, outputTokens,
                String.format(java.util.Locale.ROOT, "%.8f", estimatedCost), citationCount);
    }

    private long approximateTokens(String value) {
        return value == null || value.isBlank() ? 0 : Math.max(1, (value.length() + 3L) / 4L);
    }

    private String safeTag(String value) {
        return value == null ? "unknown" : value.replaceAll("[^A-Za-z0-9_-]", "_");
    }
}
