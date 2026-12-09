package com.finpilot.wallet.service;

import com.finpilot.wallet.entity.OutboxEvent;
import com.finpilot.wallet.repository.OutboxEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.TimeUnit;

@Component
@ConditionalOnProperty(name = "app.outbox.publisher.enabled", havingValue = "true", matchIfMissing = true)
public class OutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);
    private static final int MAX_ERROR_LENGTH = 2_000;

    private final OutboxEventRepository events;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final String topic;
    private final String paymentTopic;
    private final int batchSize;
    private final Duration sendTimeout;
    private final Duration retryBaseDelay;
    private final Duration retryMaxDelay;
    private final int maxAttempts;

    @Autowired
    public OutboxPublisher(OutboxEventRepository events,
                           KafkaTemplate<String, String> kafkaTemplate,
                           @Value("${app.kafka.transfer-events-topic}") String topic,
                           @Value("${app.kafka.payment-events-topic:finpilot.payment-events.v1}") String paymentTopic,
                           @Value("${app.outbox.publisher.batch-size:50}") int batchSize,
                           @Value("${app.outbox.publisher.send-timeout:5s}") Duration sendTimeout,
                           @Value("${app.outbox.publisher.retry-base-delay:5s}") Duration retryBaseDelay,
                           @Value("${app.outbox.publisher.retry-max-delay:15m}") Duration retryMaxDelay,
                           @Value("${app.outbox.publisher.max-attempts:12}") int maxAttempts) {
        this.events = events;
        this.kafkaTemplate = kafkaTemplate;
        this.topic = topic;
        this.paymentTopic = paymentTopic;
        this.batchSize = batchSize;
        this.sendTimeout = sendTimeout;
        this.retryBaseDelay = retryBaseDelay;
        this.retryMaxDelay = retryMaxDelay;
        this.maxAttempts = Math.max(1, maxAttempts);
    }

    public OutboxPublisher(OutboxEventRepository events, KafkaTemplate<String, String> kafkaTemplate,
                           String topic, int batchSize, Duration sendTimeout,
                           Duration retryBaseDelay, Duration retryMaxDelay) {
        this(events, kafkaTemplate, topic, "finpilot.payment-events.v1", batchSize, sendTimeout,
                retryBaseDelay, retryMaxDelay, 12);
    }

    @Scheduled(fixedDelayString = "${app.outbox.publisher.fixed-delay:1000}")
    @Transactional
    public void publishReadyEvents() {
        Instant now = Instant.now();
        List<OutboxEvent> readyEvents = events.lockReadyToPublish(now, batchSize);
        for (OutboxEvent event : readyEvents) {
            try {
                String destination = event.getEventType().startsWith("payment.") ? paymentTopic : topic;
                kafkaTemplate.send(destination, event.getAggregateId().toString(), event.getPayload())
                        .get(sendTimeout.toMillis(), TimeUnit.MILLISECONDS);
                event.markPublished(Instant.now());
                log.info("Published outbox event {} ({})", event.getId(), event.getEventType());
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                recordFailure(event, exception);
            } catch (Exception exception) {
                recordFailure(event, exception);
            }
        }
    }

    private void recordFailure(OutboxEvent event, Exception exception) {
        int nextAttempt = event.getAttemptCount() + 1;
        String message = exception.getClass().getSimpleName() + ": " + String.valueOf(exception.getMessage());
        if (message.length() > MAX_ERROR_LENGTH) {
            message = message.substring(0, MAX_ERROR_LENGTH);
        }
        if (nextAttempt >= maxAttempts) {
            event.recordDeadLetter(message, Instant.now());
            log.error("Outbox event {} reached the {} attempt limit and was marked dead", event.getId(), maxAttempts);
            return;
        }
        Duration delay = retryDelay(nextAttempt);
        event.recordFailure(message, Instant.now().plus(delay));
        log.warn("Outbox event {} failed on attempt {}; retrying after {}", event.getId(), nextAttempt, delay);
    }

    private Duration retryDelay(int attempt) {
        int multiplierPower = Math.min(Math.max(attempt - 1, 0), 30);
        long multiplier = 1L << multiplierPower;
        long seconds;
        try {
            seconds = Math.multiplyExact(retryBaseDelay.toSeconds(), multiplier);
        } catch (ArithmeticException exception) {
            seconds = Long.MAX_VALUE;
        }
        return Duration.ofSeconds(Math.min(seconds, retryMaxDelay.toSeconds()));
    }
}
