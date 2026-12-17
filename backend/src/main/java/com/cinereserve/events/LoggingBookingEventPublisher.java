package com.cinereserve.events;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Used when Kafka is OFF (the default). Lets you run the JAR with no broker installed:
 * the "event" is just a log line.
 */
@Component
@ConditionalOnProperty(name = "cinereserve.kafka.enabled", havingValue = "false", matchIfMissing = true)
public class LoggingBookingEventPublisher implements BookingEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(LoggingBookingEventPublisher.class);

    @Override
    public void publish(BookingConfirmedEvent event) {
        log.info("[event - Kafka disabled] {} {} seats={} user={}",
                BookingConfirmedEvent.TOPIC, event.reference(), event.seats(), event.userEmail());
    }
}
