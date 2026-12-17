package com.cinereserve.events;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/**
 * Sends the event to Kafka as JSON. Key = bookingId, so every message about the same booking lands
 * in the same partition and stays in order.
 *
 * Failures are logged, never thrown: the customer's booking is already committed and must not fail
 * because a message broker is down. (Production fix: the transactional outbox pattern, ARCHITECTURE.md 12.4.)
 */
@Component
@ConditionalOnProperty(name = "cinereserve.kafka.enabled", havingValue = "true")
public class KafkaBookingEventPublisher implements BookingEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(KafkaBookingEventPublisher.class);

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;

    public KafkaBookingEventPublisher(KafkaTemplate<String, String> kafkaTemplate, ObjectMapper objectMapper) {
        this.kafkaTemplate = kafkaTemplate;
        this.objectMapper = objectMapper;
    }

    @Override
    public void publish(BookingConfirmedEvent event) {
        try {
            String json = objectMapper.writeValueAsString(event);
            kafkaTemplate.send(BookingConfirmedEvent.TOPIC, String.valueOf(event.bookingId()), json)
                    .whenComplete((result, error) -> {
                        if (error != null) {
                            log.error("Could not publish {} for booking {}", BookingConfirmedEvent.TOPIC,
                                    event.reference(), error);
                        } else {
                            log.info("Published {} for booking {} to partition {} offset {}",
                                    BookingConfirmedEvent.TOPIC, event.reference(),
                                    result.getRecordMetadata().partition(), result.getRecordMetadata().offset());
                        }
                    });
        } catch (Exception e) {
            log.error("Could not publish {} for booking {}", BookingConfirmedEvent.TOPIC, event.reference(), e);
        }
    }
}
