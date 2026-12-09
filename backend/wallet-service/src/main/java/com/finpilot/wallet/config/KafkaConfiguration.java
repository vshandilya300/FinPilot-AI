package com.finpilot.wallet.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.TopicPartition;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.util.backoff.FixedBackOff;

@Configuration
public class KafkaConfiguration {

    @Bean
    @ConditionalOnProperty(name = "app.kafka.topic-provisioning.enabled", havingValue = "true", matchIfMissing = true)
    NewTopic transferEventsTopic(@Value("${app.kafka.transfer-events-topic}") String topicName) {
        return TopicBuilder.name(topicName).partitions(3).replicas(1).build();
    }

    @Bean
    @ConditionalOnProperty(name = "app.kafka.topic-provisioning.enabled", havingValue = "true", matchIfMissing = true)
    NewTopic transferEventsDeadLetterTopic(@Value("${app.kafka.transfer-events-topic}") String topicName) {
        return TopicBuilder.name(topicName + ".DLT").partitions(3).replicas(1).build();
    }

    @Bean
    @ConditionalOnProperty(name = "app.kafka.topic-provisioning.enabled", havingValue = "true", matchIfMissing = true)
    NewTopic paymentEventsTopic(@Value("${app.kafka.payment-events-topic:finpilot.payment-events.v1}") String topicName) {
        return TopicBuilder.name(topicName).partitions(3).replicas(1).build();
    }

    @Bean
    @ConditionalOnProperty(name = "app.kafka.topic-provisioning.enabled", havingValue = "true", matchIfMissing = true)
    NewTopic paymentEventsDeadLetterTopic(@Value("${app.kafka.payment-events-topic:finpilot.payment-events.v1}") String topicName) {
        return TopicBuilder.name(topicName + ".DLT").partitions(3).replicas(1).build();
    }

    @Bean
    DefaultErrorHandler transferNotificationErrorHandler(KafkaTemplate<String, String> kafkaTemplate) {
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(kafkaTemplate,
                (record, exception) -> new TopicPartition(record.topic() + ".DLT", record.partition()));
        return new DefaultErrorHandler(recoverer, new FixedBackOff(1_000L, 3L));
    }
}
