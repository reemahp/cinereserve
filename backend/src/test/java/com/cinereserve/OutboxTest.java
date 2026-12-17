package com.cinereserve;

import static org.assertj.core.api.Assertions.assertThat;

import com.cinereserve.booking.BookingDtos.BookingDto;
import com.cinereserve.booking.BookingDtos.BookingRequest;
import com.cinereserve.booking.BookingService;
import com.cinereserve.events.BookingConfirmedEvent;
import com.cinereserve.events.OutboxEvent;
import com.cinereserve.events.OutboxRelay;
import com.cinereserve.events.OutboxRepository;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.support.TransactionTemplate;

/** The outbox: paying writes an event row in the same transaction; the relay sends it and retries on failure. */
@SpringBootTest(properties = {
        "cinereserve.seed.enabled=false",
        "cinereserve.booking.expiry-job-enabled=false",
        "cinereserve.outbox.relay-enabled=false"})
@Import(TestShows.class)
class OutboxTest {

    @Autowired BookingService bookingService;
    @Autowired OutboxRepository outboxRepository;
    @Autowired TestShows testShows;
    @Autowired TransactionTemplate tx;

    TestShows.Fixture f;

    @BeforeEach
    void setUp() {
        outboxRepository.deleteAll();
        f = testShows.create(1);
    }

    @Test
    void payingWritesExactlyOneOutboxEvent_holdingWritesNone() {
        BookingDto held = bookingService.hold(f.userIds().get(0),
                new BookingRequest(f.showId(), List.of(f.showSeatIds().get(0))));
        assertThat(outboxRepository.count()).isZero();

        bookingService.pay(f.userIds().get(0), held.id(), BookingFlowTest.GOOD_CARD);

        List<OutboxEvent> events = outboxRepository.findAll();
        assertThat(events).hasSize(1);
        assertThat(events.get(0).getTopic()).isEqualTo(BookingConfirmedEvent.TOPIC);
        assertThat(events.get(0).getAggregateId()).isEqualTo(String.valueOf(held.id()));
        assertThat(events.get(0).getPayload()).contains(held.reference());
        assertThat(events.get(0).getPublishedAt()).isNull();
    }

    @Test
    void relay_sendsInOrder_andStopsAtFirstFailureToRetryLater() {
        outboxRepository.save(new OutboxEvent("t", "1", "{\"n\":1}"));
        outboxRepository.save(new OutboxEvent("t", "2", "{\"n\":2}"));
        outboxRepository.save(new OutboxEvent("t", "3", "{\"n\":3}"));

        List<String> sent = new ArrayList<>();
        // Broker accepts the first message, then is "down".
        OutboxRelay flaky = new OutboxRelay(outboxRepository, (topic, key, payload) -> {
            if (key.equals("2")) {
                throw new IllegalStateException("broker down");
            }
            sent.add(key);
        });
        tx.executeWithoutResult(s -> flaky.relay());

        assertThat(sent).containsExactly("1");
        List<OutboxEvent> pending = outboxRepository.findUnpublished(PageRequest.of(0, 10));
        assertThat(pending).extracting(OutboxEvent::getAggregateId).containsExactly("2", "3");
        assertThat(pending.get(0).getAttempts()).isEqualTo(1);
        assertThat(pending.get(0).getLastError()).contains("broker down");

        // Broker is back: the rest go out, still in order.
        OutboxRelay healthy = new OutboxRelay(outboxRepository, (topic, key, payload) -> sent.add(key));
        tx.executeWithoutResult(s -> healthy.relay());

        assertThat(sent).containsExactly("1", "2", "3");
        assertThat(outboxRepository.countByPublishedAtIsNull()).isZero();
    }
}
