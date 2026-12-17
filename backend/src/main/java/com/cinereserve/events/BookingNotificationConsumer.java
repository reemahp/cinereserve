package com.cinereserve.events;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * The "notification service". In this version it lives in the same app and only logs the e-mail it
 * WOULD send; later it can become its own service without changing the event contract.
 *
 * Kafka delivers at-least-once, so the same message can arrive twice. We remember the booking ids
 * we have handled and skip repeats (idempotency). In production this set lives in a database.
 */
@Component
@ConditionalOnProperty(name = "cinereserve.kafka.enabled", havingValue = "true")
public class BookingNotificationConsumer {

    private static final Logger log = LoggerFactory.getLogger(BookingNotificationConsumer.class);

    private final ObjectMapper objectMapper;
    private final Set<Long> handled = ConcurrentHashMap.newKeySet();

    public BookingNotificationConsumer(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = BookingConfirmedEvent.TOPIC)
    public void onMessage(String json) {
        try {
            BookingConfirmedEvent event = objectMapper.readValue(json, BookingConfirmedEvent.class);
            if (!handled.add(event.bookingId())) {
                log.info("Duplicate message for booking {} ignored", event.reference());
                return;
            }
            log.info("[notification] To: {} | Hi {}, your booking {} for '{}' at {} is confirmed. Seats: {}. Total: {}",
                    event.userEmail(), event.userName(), event.reference(), event.movieTitle(),
                    event.theatreName(), String.join(", ", event.seats()), event.totalAmount());
        } catch (Exception e) {
            log.error("Could not process booking.confirmed message: {}", json, e);
        }
    }
}
