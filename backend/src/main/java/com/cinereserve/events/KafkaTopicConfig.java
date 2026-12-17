package com.cinereserve.events;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/**
 * Creates the topics on startup when Kafka is enabled (3 partitions, 1 replica = single local broker).
 * The dead-letter topic has the same partition count, because a failed record goes to the same partition.
 */
@Configuration
@ConditionalOnProperty(name = "cinereserve.kafka.enabled", havingValue = "true")
public class KafkaTopicConfig {

    @Bean
    public NewTopic bookingConfirmedTopic() {
        return TopicBuilder.name(BookingConfirmedEvent.TOPIC).partitions(3).replicas(1).build();
    }

    @Bean
    public NewTopic bookingConfirmedDeadLetterTopic() {
        return TopicBuilder.name(BookingConfirmedEvent.TOPIC + KafkaErrorHandlingConfig.DLT_SUFFIX)
                .partitions(3).replicas(1).build();
    }
}
