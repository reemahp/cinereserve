package com.cinereserve.events;

import org.apache.kafka.common.TopicPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

/**
 * What happens when a listener throws: retry a few times with a pause, then publish the original
 * message to "<topic>.DLT" (same partition) and move on. Spring Boot plugs this CommonErrorHandler
 * bean into every @KafkaListener automatically.
 */
@Configuration
@ConditionalOnProperty(name = "cinereserve.kafka.enabled", havingValue = "true")
public class KafkaErrorHandlingConfig {

    public static final String DLT_SUFFIX = ".DLT";
    private static final Logger log = LoggerFactory.getLogger(KafkaErrorHandlingConfig.class);

    @Bean
    public CommonErrorHandler kafkaErrorHandler(KafkaOperations<Object, Object> kafkaOperations,
                                                @Value("${cinereserve.kafka.retry-interval-ms:1000}") long intervalMs,
                                                @Value("${cinereserve.kafka.retries:3}") long retries) {
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(kafkaOperations,
                (record, ex) -> {
                    log.warn("Giving up on {}-{}@{} after {} retries, sending to dead-letter topic: {}",
                            record.topic(), record.partition(), record.offset(), retries, ex.getMessage());
                    return new TopicPartition(record.topic() + DLT_SUFFIX, record.partition());
                });
        return new DefaultErrorHandler(recoverer, new FixedBackOff(intervalMs, retries));
    }
}
