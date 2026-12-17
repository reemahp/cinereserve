package com.cinereserve.booking;

import com.cinereserve.catalog.Seat;
import com.cinereserve.catalog.Show;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import java.time.Instant;

/**
 * THE INVENTORY: one row per (show, physical seat). This is the only table where concurrency matters.
 *
 * Correctness comes from three layers (see docs/ARCHITECTURE.md section 8):
 *   1. SELECT ... FOR UPDATE row lock in ShowSeatRepository.lockSeats (primary defence)
 *   2. @Version optimistic locking below (safety net)
 *   3. unique (show_id, seat_id) constraint
 */
@Entity
@Table(name = "show_seats",
        uniqueConstraints = @UniqueConstraint(name = "uk_show_seat", columnNames = {"show_id", "seat_id"}),
        indexes = @Index(name = "idx_show_seats_show", columnList = "show_id"))
public class ShowSeat {

    // Sequence (not IDENTITY) so Hibernate can insert hundreds of rows in JDBC batches.
    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "show_seat_seq")
    @SequenceGenerator(name = "show_seat_seq", sequenceName = "show_seat_seq", allocationSize = 50)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "show_id")
    private Show show;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "seat_id")
    private Seat seat;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SeatStatus status = SeatStatus.AVAILABLE;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "booking_id")
    private Booking booking;

    /** Hibernate adds "AND version = ?" to every UPDATE and bumps it. A stale writer updates 0 rows and fails. */
    @Version
    private Long version;

    protected ShowSeat() {
        // required by JPA
    }

    public ShowSeat(Show show, Seat seat) {
        this.show = show;
        this.seat = seat;
        this.status = SeatStatus.AVAILABLE;
    }

    public Long getId() {
        return id;
    }

    public Show getShow() {
        return show;
    }

    public Seat getSeat() {
        return seat;
    }

    public SeatStatus getStatus() {
        return status;
    }

    public Booking getBooking() {
        return booking;
    }

    public Long getVersion() {
        return version;
    }

    /**
     * Can somebody take this seat right now? Yes if it is AVAILABLE, or if it is HELD by a booking whose
     * hold has run out (or was cancelled) but that the expiry job has not cleaned up yet. This way a
     * stale hold never blocks a seat, even if the job is late.
     */
    public boolean isFreeAt(Instant now) {
        return status == SeatStatus.AVAILABLE
                || (status == SeatStatus.HELD && (booking == null || !booking.isActiveHold(now)));
    }

    /** The status a customer should see: an expired hold looks AVAILABLE. */
    public SeatStatus visibleStatusAt(Instant now) {
        return status == SeatStatus.HELD && isFreeAt(now) ? SeatStatus.AVAILABLE : status;
    }

    public void hold(Booking booking) {
        this.status = SeatStatus.HELD;
        this.booking = booking;
    }

    /** HELD -> BOOKED after the booking's payment succeeded. */
    public void confirm() {
        this.status = SeatStatus.BOOKED;
    }

    public void release() {
        this.status = SeatStatus.AVAILABLE;
        this.booking = null;
    }
}
