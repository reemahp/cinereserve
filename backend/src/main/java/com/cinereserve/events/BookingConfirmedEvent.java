package com.cinereserve.events;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * The fact "booking X was confirmed". Used twice:
 *  - as an in-process Spring event (published inside the booking transaction), and
 *  - as the JSON message value on the Kafka topic "booking.confirmed".
 */
public record BookingConfirmedEvent(
        Long bookingId,
        String reference,
        Long userId,
        String userEmail,
        String userName,
        String movieTitle,
        String theatreName,
        Instant startTime,
        List<String> seats,
        BigDecimal totalAmount,
        Instant occurredAt) {

    public static final String TOPIC = "booking.confirmed";
}
