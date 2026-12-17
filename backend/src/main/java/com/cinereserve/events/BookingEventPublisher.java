package com.cinereserve.events;

/** Where confirmed-booking events go. Two implementations: log-only (default) and Kafka. */
public interface BookingEventPublisher {

    void publish(BookingConfirmedEvent event);
}
