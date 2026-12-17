package com.cinereserve;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cinereserve.booking.BookingDtos.BookingDto;
import com.cinereserve.booking.BookingDtos.BookingRequest;
import com.cinereserve.booking.BookingRepository;
import com.cinereserve.booking.BookingService;
import com.cinereserve.booking.BookingStatus;
import com.cinereserve.booking.HoldExpiryJob;
import com.cinereserve.booking.SeatStatus;
import com.cinereserve.booking.ShowSeatRepository;
import com.cinereserve.common.ApiException;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/**
 * hold-minutes=0 makes every hold expire the moment it is created, so we can test expiry without waiting.
 * The scheduled job is switched off; the tests call it by hand.
 */
@SpringBootTest(properties = {
        "cinereserve.seed.enabled=false",
        "cinereserve.booking.hold-minutes=0",
        "cinereserve.booking.expiry-sweep-ms=3600000"})
@Import(TestShows.class)
class HoldExpiryTest {

    @Autowired BookingService bookingService;
    @Autowired BookingRepository bookingRepository;
    @Autowired ShowSeatRepository showSeatRepository;
    @Autowired HoldExpiryJob expiryJob;
    @Autowired TestShows testShows;

    TestShows.Fixture f;

    @BeforeEach
    void setUp() {
        f = testShows.create(2);
    }

    @Test
    void expiredHold_cannotBePaid() {
        BookingDto held = bookingService.hold(f.userIds().get(0),
                new BookingRequest(f.showId(), List.of(f.showSeatIds().get(0))));

        assertThatThrownBy(() -> bookingService.pay(f.userIds().get(0), held.id(), BookingFlowTest.GOOD_CARD))
                .extracting(e -> ((ApiException) e).getCode()).isEqualTo("HOLD_EXPIRED");
    }

    @Test
    void expiryJob_releasesSeatsAndMarksBookingExpired() {
        Long seat = f.showSeatIds().get(0);
        BookingDto held = bookingService.hold(f.userIds().get(0), new BookingRequest(f.showId(), List.of(seat)));

        expiryJob.releaseExpiredHolds();

        assertThat(showSeatRepository.findById(seat).orElseThrow().getStatus()).isEqualTo(SeatStatus.AVAILABLE);
        assertThat(bookingRepository.findById(held.id()).orElseThrow().getStatus()).isEqualTo(BookingStatus.EXPIRED);
    }

    @Test
    void expiredHold_seatCanBeTakenBeforeTheJobRuns() {
        Long a1 = f.showSeatIds().get(0);
        Long a2 = f.showSeatIds().get(1);
        BookingDto first = bookingService.hold(f.userIds().get(0), new BookingRequest(f.showId(), List.of(a1, a2)));

        // Second user takes A1 from the expired hold; no job has run yet.
        BookingDto second = bookingService.hold(f.userIds().get(1), new BookingRequest(f.showId(), List.of(a1)));

        assertThat(second.status()).isEqualTo("PENDING_PAYMENT");
        assertThat(bookingRepository.findById(first.id()).orElseThrow().getStatus()).isEqualTo(BookingStatus.EXPIRED);
        assertThat(showSeatRepository.findById(a1).orElseThrow().getBooking().getId()).isEqualTo(second.id());
        assertThat(showSeatRepository.findById(a2).orElseThrow().getStatus()).isEqualTo(SeatStatus.HELD);

        // The job frees A2, which still belongs to the EXPIRED first booking (and A1, as the second hold
        // has run out too with hold-minutes=0).
        expiryJob.releaseExpiredHolds();
        assertThat(showSeatRepository.findById(a2).orElseThrow().getStatus()).isEqualTo(SeatStatus.AVAILABLE);
        assertThat(showSeatRepository.findById(a1).orElseThrow().getStatus()).isEqualTo(SeatStatus.AVAILABLE);
    }
}
