package com.cinereserve.live;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Live seat-map updates with Server-Sent Events (SSE).
 *
 * SSE is a long-lived HTTP response the server keeps writing to ("text/event-stream"). It is one-way
 * (server -> browser), works through normal HTTP/proxies, and the browser's EventSource reconnects by
 * itself. Perfect for "seat A5 just got taken"; WebSockets would be overkill.
 *
 * - Each open seat page subscribes to its show: GET /api/shows/{id}/seats/stream.
 * - After a booking transaction COMMITS, we send event "seats" with the changed seat ids + statuses.
 * - A comment line every 20 s keeps proxies from closing idle connections.
 *
 * Scaling note: subscribers are held in THIS instance's memory. With several instances, each one
 * must also hear about changes made by the others (e.g. via a Kafka/Redis topic). See ARCHITECTURE.md 9.5.
 */
@Component
public class SeatUpdateBroadcaster {

    private static final Logger log = LoggerFactory.getLogger(SeatUpdateBroadcaster.class);

    private final Map<Long, Set<SseEmitter>> subscribers = new ConcurrentHashMap<>();
    private final long timeoutMs;

    public SeatUpdateBroadcaster(@Value("${cinereserve.live.timeout-ms:1800000}") long timeoutMs,
                                 MeterRegistry meterRegistry) {
        this.timeoutMs = timeoutMs;
        Gauge.builder("cinereserve.live.subscribers", this, SeatUpdateBroadcaster::subscriberCount)
                .description("Open seat-map live connections")
                .register(meterRegistry);
    }

    public SseEmitter subscribe(Long showId) {
        SseEmitter emitter = new SseEmitter(timeoutMs); // the browser reconnects after a timeout
        Set<SseEmitter> set = subscribers.computeIfAbsent(showId, id -> new CopyOnWriteArraySet<>());
        set.add(emitter);
        Runnable remove = () -> {
            set.remove(emitter);
            subscribers.computeIfPresent(showId, (id, s) -> s.isEmpty() ? null : s);
        };
        emitter.onCompletion(remove);
        emitter.onTimeout(remove);
        emitter.onError(e -> remove.run());
        try {
            // First message: lets the client know the stream is live (and flushes headers through proxies).
            emitter.send(SseEmitter.event().name("ready").data("{\"showId\":" + showId + "}", MediaType.APPLICATION_JSON));
        } catch (IOException e) {
            remove.run();
        }
        return emitter;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onSeatsChanged(SeatsChangedEvent event) {
        Set<SseEmitter> set = subscribers.get(event.showId());
        if (set == null || set.isEmpty()) {
            return;
        }
        for (SseEmitter emitter : set) {
            try {
                emitter.send(SseEmitter.event().name("seats").data(event.seats(), MediaType.APPLICATION_JSON));
            } catch (IOException | IllegalStateException e) {
                // the browser went away; the onError/onCompletion callbacks clean up
                set.remove(emitter);
            }
        }
        log.debug("Sent {} seat change(s) of show {} to {} subscriber(s)", event.seats().size(), event.showId(), set.size());
    }

    @Scheduled(fixedDelayString = "${cinereserve.live.heartbeat-ms:20000}")
    public void heartbeat() {
        subscribers.values().forEach(set -> set.forEach(emitter -> {
            try {
                emitter.send(SseEmitter.event().comment("keep-alive"));
            } catch (IOException | IllegalStateException e) {
                set.remove(emitter);
            }
        }));
    }

    public int subscriberCount() {
        return subscribers.values().stream().mapToInt(Set::size).sum();
    }
}
