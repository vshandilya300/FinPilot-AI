package com.finpilot.wallet.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.finpilot.wallet.events.TransferCompletedEvent;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class TransferNotificationConsumer {
    private final ObjectMapper mapper;
    private final NamedParameterJdbcTemplate jdbc;

    public TransferNotificationConsumer(ObjectMapper mapper, NamedParameterJdbcTemplate jdbc) {
        this.mapper = mapper;
        this.jdbc = jdbc;
    }

    @KafkaListener(topics = "${app.kafka.transfer-events-topic}", groupId = "finpilot-notifications-v1")
    @Transactional
    public void consume(String payload) throws Exception {
        TransferCompletedEvent event = mapper.readValue(payload, TransferCompletedEvent.class);
        if (event.schemaVersion() != 1 || !TransferCompletedEvent.TYPE.equals(event.eventType())) {
            throw new IllegalArgumentException("Unsupported transfer event envelope");
        }
        MapSqlParameterSource params = new MapSqlParameterSource().addValue("eventId", event.eventId())
                .addValue("eventType", event.eventType()).addValue("transfer", event.transferId())
                .addValue("sender", event.senderWalletId()).addValue("recipient", event.recipientWalletId())
                .addValue("amount", event.amountMinor()).addValue("currency", event.currency());
        int firstDelivery = jdbc.update("INSERT INTO notification_inbox(event_id,event_type) VALUES(:eventId,:eventType) ON CONFLICT(event_id) DO NOTHING", params);
        if (firstDelivery == 0) return;
        jdbc.update("""
                INSERT INTO notifications(id,event_id,user_id,transfer_id,title,message)
                SELECT gen_random_uuid(),:eventId,w.user_id,:transfer,
                       CASE WHEN w.id=:sender THEN 'Transfer sent' ELSE 'Transfer received' END,
                       CASE WHEN w.id=:sender THEN 'You sent ' ELSE 'You received ' END ||
                           to_char(:amount::numeric/100,'FM999999999999990.00') || ' ' || :currency || '.'
                FROM wallets w
                WHERE w.id IN (:sender,:recipient)
                  AND COALESCE((SELECT np.enabled FROM notification_preferences np WHERE np.user_id=w.user_id),TRUE)=TRUE
                ON CONFLICT(event_id,user_id) DO NOTHING
                """, params);
    }
}
