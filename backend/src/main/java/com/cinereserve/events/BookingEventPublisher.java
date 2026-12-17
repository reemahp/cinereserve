package com.cinereserve.events;

/**
 * Where outbox messages go. Two implementations: log-only (default) and Kafka.
 * send() must BLOCK until the message is safely stored and THROW if it is not, so the outbox relay
 * knows whether it may mark the row as published.
 */
public interface BookingEventPublisher {

    void send(String topic, String key, String payload) throws Exception;
}
