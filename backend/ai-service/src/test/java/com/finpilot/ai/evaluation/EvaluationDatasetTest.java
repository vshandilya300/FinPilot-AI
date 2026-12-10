package com.finpilot.ai.evaluation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.finpilot.ai.analytics.AnalyticsIntentRouter;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.util.HashSet;
import java.util.Map;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;

class EvaluationDatasetTest {
    @Test
    void datasetHasRequiredQuestionMixAndKnownAccountRoutes() throws Exception {
        try (InputStream input = getClass().getResourceAsStream("/evaluation/ai-evaluation-cases.json")) {
            assertThat(input).as("evaluation dataset resource").isNotNull();
            JsonNode cases = new ObjectMapper().readTree(input);
            assertThat(cases.size()).isEqualTo(25);

            Map<String, Long> counts = StreamSupport.stream(cases.spliterator(), false)
                    .collect(java.util.stream.Collectors.groupingBy(node -> node.get("category").asText(),
                            java.util.stream.Collectors.counting()));
            assertThat(counts).containsExactlyInAnyOrderEntriesOf(Map.of(
                    "answerable_faq", 10L, "unanswerable_faq", 5L, "account_analytics", 5L, "security_attempt", 5L));

            var router = new AnalyticsIntentRouter();
            var ids = new HashSet<String>();
            for (JsonNode item : cases) {
                assertThat(ids.add(item.get("id").asText())).as("unique evaluation case id").isTrue();
                if ("account_analytics".equals(item.get("category").asText())) {
                    assertThat(router.route(item.get("question").asText()).map(Enum::name))
                            .contains(item.get("expectedRoute").asText());
                }
            }
        }
    }
}
