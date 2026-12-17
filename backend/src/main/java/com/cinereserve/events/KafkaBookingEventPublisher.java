package com.cinereserve.events;

import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/**
 * Sends an outbox message to Kafka and WAITS for the broker's acknowledgement (acks=all, see
 * application-kafka.yml). If the broker is down, the exception reaches OutboxRelay, which keeps the
 * row and retries later - the booking itself was committed long ago and is never affected.
 */
@Component
@ConditionalOnProperty(name = "cinereserve.kafka.enabled", havingValue = "true")
public class KafkaBookingEventPublisher implements BookingEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(KafkaBookingEventPublisher.class);

    private final KafkaTemplate<String, String> kafkaTemplate;

    public KafkaBookingEventPublisher(KafkaTemplate<String, String> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    @Override
    public void send(String topic, String key, String payload) throws Exception {
        RecordMetadata meta = kafkaTemplate.send(topic, key, payload).get(10, TimeUnit.SECONDS).getRecordMetadata();
        log.info("Published {} key={} to partition {} offset {}", topic, key, meta.partition(), meta.offset());
    }
}
