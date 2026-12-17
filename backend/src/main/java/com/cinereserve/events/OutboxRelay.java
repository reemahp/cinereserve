package com.cinereserve.events;

import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sends outbox rows to the broker, oldest first, every second.
 *
 * - A row is marked published only after the broker acknowledged it (publisher.send blocks until then).
 * - On the first failure the batch stops, so later messages never overtake an earlier one.
 * - If the app dies after sending but before marking the row, the message is sent again on restart:
 *   delivery is AT-LEAST-ONCE, so consumers must ignore duplicates (BookingNotificationConsumer does).
 * - Runs on one instance at a time is assumed; with several instances you would add
 *   "FOR UPDATE SKIP LOCKED" here or a leader lock (ARCHITECTURE.md section 12.4).
 */
@Component
@ConditionalOnProperty(name = "cinereserve.outbox.relay-enabled", havingValue = "true", matchIfMissing = true)
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);
    private static final int BATCH = 50;

    private final OutboxRepository outboxRepository;
    private final BookingEventPublisher publisher;

    public OutboxRelay(OutboxRepository outboxRepository, BookingEventPublisher publisher) {
        this.outboxRepository = outboxRepository;
        this.publisher = publisher;
    }

    @Scheduled(fixedDelayString = "${cinereserve.outbox.poll-ms:1000}")
    @Transactional
    public int relay() {
        List<OutboxEvent> batch = outboxRepository.findUnpublished(PageRequest.of(0, BATCH));
        int sent = 0;
        for (OutboxEvent event : batch) {
            try {
                publisher.send(event.getTopic(), event.getAggregateId(), event.getPayload());
                event.markPublished(Instant.now());
                sent++;
            } catch (Exception e) {
                event.markFailed(e.toString());
                log.warn("Outbox event {} not sent (attempt {}), will retry: {}",
                        event.getId(), event.getAttempts(), e.toString());
                break;
            }
        }
        return sent;
    }
}
