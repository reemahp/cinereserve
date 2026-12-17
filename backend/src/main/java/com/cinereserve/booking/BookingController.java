package com.cinereserve.booking;

import com.cinereserve.auth.AuthUser;
import com.cinereserve.booking.BookingDtos.BookingDto;
import com.cinereserve.booking.BookingDtos.BookingRequest;
import com.cinereserve.booking.BookingDtos.PaymentRequest;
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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/bookings")
public class BookingController {

    private final BookingService bookingService;

    public BookingController(BookingService bookingService) {
        this.bookingService = bookingService;
    }

    /** Step 1: hold seats. Answers 201 with a PENDING_PAYMENT booking and its expiresAt. */
    @PostMapping
    public ResponseEntity<BookingDto> hold(@AuthenticationPrincipal AuthUser user,
                                           @Valid @RequestBody BookingRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(bookingService.hold(user.id(), request));
    }

    /** Step 2: pay for the hold (mock payment). Answers the CONFIRMED booking. */
    @PostMapping("/{id}/pay")
    public BookingDto pay(@AuthenticationPrincipal AuthUser user, @PathVariable Long id,
                          @Valid @RequestBody PaymentRequest payment) {
        return bookingService.pay(user.id(), id, payment);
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
