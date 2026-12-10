package com.finpilot.ai.service;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class AiRequestObserverTest {
    @Test
    void recordsFixedTagsLatencyTokenEstimatesAndConfiguredCostWithoutPromptLabels() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        AiRequestObserver observer = new AiRequestObserver(registry, 1, 2);

        observer.record("MONTHLY_SPEND", "success", Duration.ofMillis(37), "How much?", "About $20.", 0);

        assertThat(registry.get("finpilot.ai.requests").tag("route", "MONTHLY_SPEND").tag("outcome", "success").counter().count()).isEqualTo(1);
        assertThat(registry.get("finpilot.ai.request.duration").tag("route", "MONTHLY_SPEND").timer().totalTime(java.util.concurrent.TimeUnit.MILLISECONDS)).isEqualTo(37);
        assertThat(registry.get("finpilot.ai.estimated.tokens").tag("direction", "input").counter().count()).isEqualTo(3);
        assertThat(registry.get("finpilot.ai.estimated.tokens").tag("direction", "output").counter().count()).isEqualTo(3);
        assertThat(registry.get("finpilot.ai.estimated.cost.usd").counter().count()).isEqualTo(0.000009);
        assertThat(registry.getMeters()).noneMatch(meter -> meter.getId().getTag("question") != null);
    }
}
