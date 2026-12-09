package com.finpilot.wallet.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.finpilot.wallet.events.PaymentOperationEvent;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class PaymentOperationEventConsumer {
    private final ObjectMapper mapper;
    private final NamedParameterJdbcTemplate jdbc;

    public PaymentOperationEventConsumer(ObjectMapper mapper, NamedParameterJdbcTemplate jdbc) {
        this.mapper = mapper;
        this.jdbc = jdbc;
    }

    @KafkaListener(topics = "${app.kafka.payment-events-topic:finpilot.payment-events.v1}", groupId = "finpilot-payments-v1")
    @Transactional
    public void consume(String payload) throws Exception {
        PaymentOperationEvent event = mapper.readValue(payload, PaymentOperationEvent.class);
        if (event.schemaVersion() != 1 || !(PaymentOperationEvent.COMPLETED.equals(event.eventType())
                || PaymentOperationEvent.FAILED.equals(event.eventType()))) {
            throw new IllegalArgumentException("Unsupported payment event envelope");
        }
        jdbc.update("""
                INSERT INTO payment_operation_event_inbox(event_id,operation_id,event_type)
                VALUES(:event,:operation,:type) ON CONFLICT(event_id) DO NOTHING
                """, new MapSqlParameterSource().addValue("event", event.eventId())
                .addValue("operation", event.operationId()).addValue("type", event.eventType()));
    }
}
