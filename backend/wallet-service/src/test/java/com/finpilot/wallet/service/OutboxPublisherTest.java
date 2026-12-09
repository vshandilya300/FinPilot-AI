package com.finpilot.wallet.service;

import com.finpilot.wallet.entity.OutboxEvent;
import com.finpilot.wallet.repository.OutboxEventRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.support.SendResult;
import org.springframework.kafka.core.KafkaTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OutboxPublisherTest {

    @Mock private OutboxEventRepository events;
    @Mock private KafkaTemplate<String, String> kafkaTemplate;

    @Test
    void marksEventPublishedWhenKafkaAcknowledgesIt() {
        Instant createdAt = Instant.now();
        OutboxEvent event = new OutboxEvent(UUID.randomUUID(), UUID.randomUUID(),
                "transfer.completed.v1", "{\"eventId\":\"event-1\"}", createdAt);
        when(events.lockReadyToPublish(any(), eq(10))).thenReturn(List.of(event));
        when(kafkaTemplate.send("finpilot.transfer-events.v1", event.getAggregateId().toString(), event.getPayload()))
                .thenReturn(CompletableFuture.completedFuture(null));
        OutboxPublisher publisher = publisher();

        publisher.publishReadyEvents();

        assertThat(event.getPublishedAt()).isNotNull();
        assertThat(event.getLastError()).isNull();
        assertThat(event.getAttemptCount()).isZero();
    }

    @Test
    void recordsFailureAndSchedulesExponentialRetry() {
        Instant createdAt = Instant.now();
        OutboxEvent event = new OutboxEvent(UUID.randomUUID(), UUID.randomUUID(),
                "transfer.completed.v1", "{}", createdAt);
        CompletableFuture<SendResult<String, String>> failed = new CompletableFuture<>();
        failed.completeExceptionally(new IllegalStateException("broker unavailable"));
        when(events.lockReadyToPublish(any(), eq(10))).thenReturn(List.of(event));
        when(kafkaTemplate.send("finpilot.transfer-events.v1", event.getAggregateId().toString(), event.getPayload()))
                .thenReturn(failed);
        OutboxPublisher publisher = publisher();

        publisher.publishReadyEvents();

        assertThat(event.getPublishedAt()).isNull();
        assertThat(event.getAttemptCount()).isEqualTo(1);
        assertThat(event.getNextAttemptAt()).isBetween(Instant.now().plusSeconds(4), Instant.now().plusSeconds(6));
        assertThat(event.getLastError()).contains("broker unavailable");
        verify(events).lockReadyToPublish(any(), eq(10));
    }

    @Test
    void capsRetryDelayAndKeepsEventPending() {
        Instant createdAt = Instant.now();
        OutboxEvent event = new OutboxEvent(UUID.randomUUID(), UUID.randomUUID(),
                "transfer.completed.v1", "{}", createdAt);
        for (int attempt = 0; attempt < 10; attempt++) {
            event.recordFailure("previous failure", Instant.now());
        }
        CompletableFuture<SendResult<String, String>> failed = new CompletableFuture<>();
        failed.completeExceptionally(new IllegalStateException("broker unavailable"));
        when(events.lockReadyToPublish(any(), eq(10))).thenReturn(List.of(event));
        when(kafkaTemplate.send("finpilot.transfer-events.v1", event.getAggregateId().toString(), event.getPayload()))
                .thenReturn(failed);

        publisher().publishReadyEvents();

        assertThat(event.getAttemptCount()).isEqualTo(11);
        assertThat(event.getNextAttemptAt()).isBetween(Instant.now().plus(Duration.ofMinutes(14).plusSeconds(59)),
                Instant.now().plus(Duration.ofMinutes(15).plusSeconds(1)));
        assertThat(event.getPublishedAt()).isNull();
    }

    @Test
    void terminallyMarksEventDeadAfterConfiguredRetryLimit() {
        OutboxEvent event = new OutboxEvent(UUID.randomUUID(), UUID.randomUUID(),
                "payment.completed.v1", "{}", Instant.now());
        event.recordFailure("first failure", Instant.now());
        CompletableFuture<SendResult<String, String>> failed = new CompletableFuture<>();
        failed.completeExceptionally(new IllegalStateException("broker unavailable"));
        when(events.lockReadyToPublish(any(), eq(10))).thenReturn(List.of(event));
        when(kafkaTemplate.send("finpilot.payment-events.v1", event.getAggregateId().toString(), event.getPayload()))
                .thenReturn(failed);
        OutboxPublisher publisher = new OutboxPublisher(events, kafkaTemplate, "finpilot.transfer-events.v1",
                "finpilot.payment-events.v1", 10, Duration.ofSeconds(1), Duration.ofSeconds(5),
                Duration.ofMinutes(15), 2);

        publisher.publishReadyEvents();

        assertThat(event.getAttemptCount()).isEqualTo(2);
        assertThat(event.getDeadLetteredAt()).isNotNull();
        assertThat(event.getLastError()).contains("broker unavailable");
    }

    private OutboxPublisher publisher() {
        return new OutboxPublisher(events, kafkaTemplate, "finpilot.transfer-events.v1", 10,
                Duration.ofSeconds(1), Duration.ofSeconds(5), Duration.ofMinutes(15));
    }
}
