package com.cinereserve;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cinereserve.booking.BookingDtos.BookingDto;
import com.cinereserve.booking.BookingDtos.BookingRequest;
import com.cinereserve.booking.BookingDtos.PaymentRequest;
import com.cinereserve.booking.BookingService;
import com.cinereserve.booking.SeatStatus;
import com.cinereserve.booking.ShowSeatRepository;
import com.cinereserve.common.ApiException;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/** v0.2 buying flow: hold -> pay, declined cards and cancelling a hold. */
@SpringBootTest(properties = {"cinereserve.seed.enabled=false", "cinereserve.booking.expiry-job-enabled=false"})
@Import(TestShows.class)
public class BookingFlowTest {

    static final PaymentRequest GOOD_CARD = new PaymentRequest("Test User", "4242 4242 4242 4242", "12/40", "123");
    static final PaymentRequest DECLINED_CARD = new PaymentRequest("Test User", "4000 0000 0000 0002", "12/40", "123");

    @Autowired BookingService bookingService;
    @Autowired ShowSeatRepository showSeatRepository;
    @Autowired TestShows testShows;

    TestShows.Fixture f;

    @BeforeEach
    void setUp() {
        f = testShows.create(2);
    }

    @Test
    void holdThenPay_confirmsBookingAndSeats() {
        Long seat = f.showSeatIds().get(0);
        BookingDto held = bookingService.hold(f.userIds().get(0), new BookingRequest(f.showId(), List.of(seat)));

        assertThat(held.status()).isEqualTo("PENDING_PAYMENT");
        assertThat(held.expiresAt()).isNotNull();
        assertThat(status(seat)).isEqualTo(SeatStatus.HELD);

        BookingDto paid = bookingService.pay(f.userIds().get(0), held.id(), GOOD_CARD);

        assertThat(paid.status()).isEqualTo("CONFIRMED");
        assertThat(paid.paymentReference()).startsWith("PAY-");
        assertThat(paid.expiresAt()).isNull();
        assertThat(status(seat)).isEqualTo(SeatStatus.BOOKED);
    }

    @Test
    void heldSeat_cannotBeHeldByAnotherUser() {
        Long seat = f.showSeatIds().get(0);
        bookingService.hold(f.userIds().get(0), new BookingRequest(f.showId(), List.of(seat)));

        assertThatThrownBy(() -> bookingService.hold(f.userIds().get(1), new BookingRequest(f.showId(), List.of(seat))))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode()).isEqualTo("SEAT_UNAVAILABLE");
    }

    @Test
    void declinedCard_keepsTheHoldSoTheUserCanRetry() {
        Long seat = f.showSeatIds().get(0);
        BookingDto held = bookingService.hold(f.userIds().get(0), new BookingRequest(f.showId(), List.of(seat)));

        assertThatThrownBy(() -> bookingService.pay(f.userIds().get(0), held.id(), DECLINED_CARD))
                .extracting(e -> ((ApiException) e).getCode()).isEqualTo("PAYMENT_DECLINED");
        assertThat(status(seat)).isEqualTo(SeatStatus.HELD);

        assertThat(bookingService.pay(f.userIds().get(0), held.id(), GOOD_CARD).status()).isEqualTo("CONFIRMED");
    }

    @Test
    void invalidOrExpiredCard_isRejected() {
        BookingDto held = bookingService.hold(f.userIds().get(0),
                new BookingRequest(f.showId(), List.of(f.showSeatIds().get(0))));

        assertThatThrownBy(() -> bookingService.pay(f.userIds().get(0), held.id(),
                new PaymentRequest("T", "4242 4242 4242 4241", "12/40", "123")))
                .extracting(e -> ((ApiException) e).getCode()).isEqualTo("INVALID_CARD");
        assertThatThrownBy(() -> bookingService.pay(f.userIds().get(0), held.id(),
                new PaymentRequest("T", "4242 4242 4242 4242", "01/20", "123")))
                .extracting(e -> ((ApiException) e).getCode()).isEqualTo("CARD_EXPIRED");
    }

    @Test
    void payingTwice_isRejected() {
        BookingDto held = bookingService.hold(f.userIds().get(0),
                new BookingRequest(f.showId(), List.of(f.showSeatIds().get(0))));
        bookingService.pay(f.userIds().get(0), held.id(), GOOD_CARD);

        assertThatThrownBy(() -> bookingService.pay(f.userIds().get(0), held.id(), GOOD_CARD))
                .extracting(e -> ((ApiException) e).getCode()).isEqualTo("ALREADY_PAID");
    }

    @Test
    void cancellingAHold_freesTheSeatAndBlocksPayment() {
        Long seat = f.showSeatIds().get(0);
        BookingDto held = bookingService.hold(f.userIds().get(0), new BookingRequest(f.showId(), List.of(seat)));

        assertThat(bookingService.cancel(f.userIds().get(0), held.id()).status()).isEqualTo("CANCELLED");
        assertThat(status(seat)).isEqualTo(SeatStatus.AVAILABLE);
        assertThatThrownBy(() -> bookingService.pay(f.userIds().get(0), held.id(), GOOD_CARD))
                .extracting(e -> ((ApiException) e).getCode()).isEqualTo("BOOKING_CANCELLED");
    }

    @Test
    void otherUser_cannotPayForMyHold() {
        BookingDto held = bookingService.hold(f.userIds().get(0),
                new BookingRequest(f.showId(), List.of(f.showSeatIds().get(0))));

        assertThatThrownBy(() -> bookingService.pay(f.userIds().get(1), held.id(), GOOD_CARD))
                .extracting(e -> ((ApiException) e).getCode()).isEqualTo("NOT_FOUND");
    }

    private SeatStatus status(Long showSeatId) {
        return showSeatRepository.findById(showSeatId).orElseThrow().getStatus();
    }
}
