package com.cinereserve.metrics;

import com.cinereserve.events.OutboxRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Component;

/**
 * Business metrics, exported at /actuator/prometheus (names get a _total / _seconds suffix there).
 *
 *   cinereserve_bookings_holds_total{outcome="created|seat_unavailable"}   - the "one seat, many buyers" race
 *   cinereserve_bookings_payments_total{outcome="confirmed|declined|refunded"}
 *   cinereserve_bookings_expired_total, cinereserve_bookings_cancelled_total
 *   cinereserve_bookings_hold_duration_seconds                             - time spent in hold() incl. lock waits
 *   cinereserve_outbox_pending                                             - events not yet on Kafka
 *   cinereserve_ratelimit_rejected_total{tier}                             - 429 answers
 * See monitoring/grafana for the dashboard that charts them.
 */
@Component
public class BookingMetrics {

    private final MeterRegistry registry;
    private final Counter holdsCreated;
    private final Counter holdsRejected;
    private final Counter paymentsConfirmed;
    private final Counter paymentsDeclined;
    private final Counter paymentsRefunded;
    private final Counter expired;
    private final Counter cancelled;
    private final Timer holdTimer;

    public BookingMetrics(MeterRegistry registry, OutboxRepository outboxRepository) {
        this.registry = registry;
        holdsCreated = holds(registry, "created");
        holdsRejected = holds(registry, "seat_unavailable");
        paymentsConfirmed = payments(registry, "confirmed");
        paymentsDeclined = payments(registry, "declined");
        paymentsRefunded = payments(registry, "refunded");
        expired = Counter.builder("cinereserve.bookings.expired").description("Holds that ran out").register(registry);
        cancelled = Counter.builder("cinereserve.bookings.cancelled").description("Bookings or holds cancelled").register(registry);
        holdTimer = Timer.builder("cinereserve.bookings.hold.duration")
                .description("Time to hold seats, including waiting for row locks").register(registry);
        Gauge.builder("cinereserve.outbox.pending", outboxRepository, OutboxRepository::countByPublishedAtIsNull)
                .description("Outbox events not yet acknowledged by the broker").register(registry);
    }

    private static Counter holds(MeterRegistry registry, String outcome) {
        return Counter.builder("cinereserve.bookings.holds").tag("outcome", outcome)
                .description("Attempts to hold seats").register(registry);
    }

    private static Counter payments(MeterRegistry registry, String outcome) {
        return Counter.builder("cinereserve.bookings.payments").tag("outcome", outcome)
                .description("Payment attempts").register(registry);
    }

    public Timer holdTimer() {
        return holdTimer;
    }

    public void holdCreated() {
        holdsCreated.increment();
    }

    public void holdRejected() {
        holdsRejected.increment();
    }

    public void paymentConfirmed() {
        paymentsConfirmed.increment();
    }

    public void paymentDeclined() {
        paymentsDeclined.increment();
    }

    public void paymentRefunded() {
        paymentsRefunded.increment();
    }

    public void holdExpired() {
        expired.increment();
    }

    public void bookingCancelled() {
        cancelled.increment();
    }

    public void rateLimited(String tier) {
        registry.counter("cinereserve.ratelimit.rejected", "tier", tier).increment();
    }
}
