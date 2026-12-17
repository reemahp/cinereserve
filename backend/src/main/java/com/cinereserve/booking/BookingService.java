package com.cinereserve.booking;

import com.cinereserve.booking.BookingDtos.BookingDto;
import com.cinereserve.booking.BookingDtos.BookingRequest;
import com.cinereserve.catalog.Show;
import com.cinereserve.catalog.ShowRepository;
import com.cinereserve.common.ApiException;
import com.cinereserve.common.SeatUnavailableException;
import com.cinereserve.events.BookingConfirmedEvent;
import com.cinereserve.user.User;
import com.cinereserve.user.UserRepository;
import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The heart of the application: booking seats without ever selling one seat twice.
 * Read docs/ARCHITECTURE.md section 8 alongside this class.
 */
@Service
public class BookingService {

    private static final Logger log = LoggerFactory.getLogger(BookingService.class);
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String REFERENCE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    private final ShowRepository showRepository;
    private final ShowSeatRepository showSeatRepository;
    private final BookingRepository bookingRepository;
    private final UserRepository userRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final int maxSeats;

    public BookingService(ShowRepository showRepository,
                          ShowSeatRepository showSeatRepository,
                          BookingRepository bookingRepository,
                          UserRepository userRepository,
                          ApplicationEventPublisher eventPublisher,
                          @Value("${cinereserve.booking.max-seats:6}") int maxSeats) {
        this.showRepository = showRepository;
        this.showSeatRepository = showSeatRepository;
        this.bookingRepository = bookingRepository;
        this.userRepository = userRepository;
        this.eventPublisher = eventPublisher;
        this.maxSeats = maxSeats;
    }

    /**
     * Books all requested seats or none of them (all-or-nothing).
     * The whole method is ONE database transaction: if any exception escapes, everything rolls back.
     */
    @Transactional
    public BookingDto book(Long userId, BookingRequest request) {
        // 1. Validate. distinct + sorted gives a stable lock order (prevents deadlocks).
        List<Long> seatIds = request.showSeatIds().stream().distinct().sorted().toList();
        if (seatIds.isEmpty() || seatIds.size() > maxSeats) {
            throw ApiException.badRequest("INVALID_SEAT_COUNT",
                    "You can book between 1 and " + maxSeats + " seats at a time");
        }

        Show show = showRepository.findById(request.showId())
                .orElseThrow(() -> ApiException.notFound("Show not found"));
        if (!show.getStartTime().isAfter(Instant.now())) {
            throw ApiException.conflict("SHOW_STARTED", "This show has already started");
        }

        // 2. Lock the seat rows. From here until commit nobody else can change them;
        //    competing buyers of the same seats WAIT on this line.
        List<ShowSeat> seats = showSeatRepository.lockSeats(show.getId(), seatIds);

        if (seats.size() != seatIds.size()) {
            throw ApiException.badRequest("INVALID_SEATS", "One or more seats do not belong to this show");
        }

        // 3. Re-check state AFTER taking the lock. If a competitor committed first, the seat is BOOKED now.
        List<String> unavailable = seats.stream()
                .filter(s -> !s.isAvailable())
                .map(s -> s.getSeat().getLabel())
                .toList();
        if (!unavailable.isEmpty()) {
            log.info("Booking rejected for user {} on show {}: seats already taken {}",
                    userId, show.getId(), unavailable);
            throw new SeatUnavailableException(unavailable);
        }

        // 4. Create the booking and flip the seats.
        User user = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.notFound("User not found"));
        List<String> labels = seats.stream().map(s -> s.getSeat().getLabel()).toList();
        BigDecimal total = show.getPrice().multiply(BigDecimal.valueOf(seats.size()));

        Booking booking = new Booking(newReference(), user, show, String.join(",", labels), total);
        bookingRepository.save(booking);
        for (ShowSeat seat : seats) {
            seat.book(booking);
        }

        log.info("Booking {} confirmed for user {} on show {}: seats {}",
                booking.getReference(), userId, show.getId(), labels);

        // 5. Announce it. The listener only runs AFTER the commit succeeds (see BookingEventRelay).
        eventPublisher.publishEvent(new BookingConfirmedEvent(
                booking.getId(),
                booking.getReference(),
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                show.getMovie().getTitle(),
                show.getScreen().getTheatre().getName(),
                show.getStartTime(),
                labels,
                total,
                Instant.now()));

        return BookingDto.from(booking);
        // 6. Method returns -> Spring commits -> row locks are released -> waiting buyers continue.
    }

    @Transactional(readOnly = true)
    public List<BookingDto> myBookings(Long userId) {
        return bookingRepository.findAllForUser(userId).stream().map(BookingDto::from).toList();
    }

    @Transactional
    public BookingDto cancel(Long userId, Long bookingId) {
        // Only the owner may cancel; for anyone else the booking "does not exist".
        Booking booking = bookingRepository.findByIdAndUserId(bookingId, userId)
                .orElseThrow(() -> ApiException.notFound("Booking not found"));

        if (booking.getStatus() == BookingStatus.CANCELLED) {
            throw ApiException.conflict("ALREADY_CANCELLED", "This booking is already cancelled");
        }
        if (!booking.getShow().getStartTime().isAfter(Instant.now())) {
            throw new ApiException(HttpStatus.CONFLICT, "SHOW_STARTED",
                    "The show has already started and can no longer be cancelled");
        }

        for (ShowSeat seat : showSeatRepository.lockByBooking(booking.getId())) {
            seat.release();
        }
        booking.cancel();
        return BookingDto.from(booking);
    }

    private static String newReference() {
        StringBuilder sb = new StringBuilder("CR");
        for (int i = 0; i < 8; i++) {
            sb.append(REFERENCE_ALPHABET.charAt(RANDOM.nextInt(REFERENCE_ALPHABET.length())));
        }
        return sb.toString();
    }
}
