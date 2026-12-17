package com.cinereserve.events;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * The "notification service". In this version it lives in the same app and only logs the e-mail it
 * WOULD send; later it can become its own service without changing the event contract.
 *
 * - At-least-once: the outbox may deliver the same message twice, so we remember recently handled
 *   booking ids and skip repeats (idempotent consumer). In production this set lives in a database.
 * - Failures are THROWN, not swallowed: KafkaErrorHandlingConfig retries 3 times and then moves the
 *   message to the dead-letter topic "booking.confirmed.DLT" so one bad message cannot block the rest.
 */
@Component
@ConditionalOnProperty(name = "cinereserve.kafka.enabled", havingValue = "true")
public class BookingNotificationConsumer {

    private static final Logger log = LoggerFactory.getLogger(BookingNotificationConsumer.class);
    private static final int REMEMBER = 10_000;

    private final ObjectMapper objectMapper;
    /** Bounded "seen" set: the oldest ids are forgotten once more than REMEMBER are stored. */
    private final Set<Long> handled = Collections.synchronizedSet(Collections.newSetFromMap(
            new LinkedHashMap<>() {
                @Override
                protected boolean removeEldestEntry(Map.Entry<Long, Boolean> eldest) {
                    return size() > REMEMBER;
                }
            }));

    public BookingNotificationConsumer(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = BookingConfirmedEvent.TOPIC)
    public void onMessage(String json) throws Exception {
        BookingConfirmedEvent event = objectMapper.readValue(json, BookingConfirmedEvent.class); // throws on bad JSON
        if (event.bookingId() == null || event.userEmail() == null) {
            throw new IllegalArgumentException("booking.confirmed message without bookingId/userEmail");
        }
        if (!handled.add(event.bookingId())) {
            log.info("Duplicate message for booking {} ignored", event.reference());
            return;
        }
        log.info("[notification] To: {} | Hi {}, your booking {} for '{}' at {} is confirmed. Seats: {}. Total: {}",
                event.userEmail(), event.userName(), event.reference(), event.movieTitle(),
                event.theatreName(), String.join(", ", event.seats()), event.totalAmount());
    }

    /** Messages that failed every retry end up here. In production: alert someone / store for replay. */
    @KafkaListener(topics = BookingConfirmedEvent.TOPIC + KafkaErrorHandlingConfig.DLT_SUFFIX,
            groupId = "notification-service-dlt")
    public void onDeadLetter(String payload) {
        log.error("[dead-letter] booking.confirmed message could not be processed: {}", payload);
    }
}
