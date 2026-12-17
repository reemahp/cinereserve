package com.cinereserve.booking;

import com.cinereserve.auth.AuthUser;
import com.cinereserve.booking.BookingDtos.BookingDto;
import com.cinereserve.booking.BookingDtos.BookingRequest;
import com.cinereserve.booking.BookingDtos.PaymentRequest;
import com.cinereserve.common.SeatUnavailableException;
import com.cinereserve.idempotency.IdempotencyService;
import com.cinereserve.metrics.BookingMetrics;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/bookings")
public class BookingController {

    private final BookingService bookingService;
    private final IdempotencyService idempotency;
    private final BookingMetrics metrics;

    public BookingController(BookingService bookingService, IdempotencyService idempotency, BookingMetrics metrics) {
        this.bookingService = bookingService;
        this.idempotency = idempotency;
        this.metrics = metrics;
    }

    /** Step 1: hold seats. Answers 201 with a PENDING_PAYMENT booking and its expiresAt. */
    @PostMapping
    public ResponseEntity<BookingDto> hold(@AuthenticationPrincipal AuthUser user,
                                           @RequestHeader(name = IdempotencyService.HEADER, required = false) String key,
                                           @Valid @RequestBody BookingRequest request) {
        String operation = "hold:" + request.showId() + ":"
                + request.showSeatIds().stream().distinct().sorted().toList();
        return idempotency.run(user.id(), key, operation, BookingDto.class, () ->
                ResponseEntity.status(HttpStatus.CREATED).body(timedHold(user.id(), request)));
    }

    /** Counted here, after hold() returned, i.e. after its transaction committed. */
    private BookingDto timedHold(Long userId, BookingRequest request) {
        try {
            BookingDto held = metrics.holdTimer().recordCallable(() -> bookingService.hold(userId, request));
            metrics.holdCreated();
            return held;
        } catch (SeatUnavailableException e) {
            metrics.holdRejected();
            throw e;
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** Step 2: pay for the hold (mock payment). Answers the CONFIRMED booking. */
    @PostMapping("/{id}/pay")
    public ResponseEntity<BookingDto> pay(@AuthenticationPrincipal AuthUser user, @PathVariable Long id,
                                          @RequestHeader(name = IdempotencyService.HEADER, required = false) String key,
                                          @Valid @RequestBody PaymentRequest payment) {
        return idempotency.run(user.id(), key, "pay:" + id, BookingDto.class, () ->
                ResponseEntity.ok(bookingService.pay(user.id(), id, payment)));
    }

    @GetMapping("/{id}")
    public BookingDto get(@AuthenticationPrincipal AuthUser user, @PathVariable Long id) {
        return bookingService.getBooking(user.id(), id);
    }

    @GetMapping("/me")
    public List<BookingDto> myBookings(@AuthenticationPrincipal AuthUser user) {
        return bookingService.myBookings(user.id());
    }

    @DeleteMapping("/{id}")
    public BookingDto cancel(@AuthenticationPrincipal AuthUser user, @PathVariable Long id) {
        return bookingService.cancel(user.id(), id);
    }
}
