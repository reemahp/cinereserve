package com.cinereserve.booking;

import com.cinereserve.booking.BookingDtos.BookingDto;
import com.cinereserve.booking.BookingDtos.BookingRequest;
import com.cinereserve.booking.BookingDtos.PaymentRequest;
import com.cinereserve.catalog.Show;
import com.cinereserve.catalog.ShowRepository;
import com.cinereserve.common.ApiException;
import com.cinereserve.common.SeatUnavailableException;
import com.cinereserve.events.BookingConfirmedEvent;
import com.cinereserve.events.OutboxWriter;
import com.cinereserve.live.SeatsChangedEvent;
import com.cinereserve.metrics.BookingMetrics;
import com.cinereserve.payment.MockPaymentGateway;
import com.cinereserve.user.User;
import com.cinereserve.user.UserRepository;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The heart of the application: booking seats without ever selling one seat twice.
 * Buying is two steps since v0.2: hold() reserves seats for a few minutes, pay() confirms them.
 *
 * Every write transaction here runs at READ COMMITTED. The algorithm relies on it: after waiting for a
 * row lock, the next plain SELECT must see what the lock holder committed (e.g. the booking that now
 * owns the seat). PostgreSQL and H2 default to READ COMMITTED; MySQL defaults to REPEATABLE READ, where
 * that SELECT would read an older snapshot and miss the new booking (MySqlConcurrentBookingTest found this).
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
    private final OutboxWriter outboxWriter;
    private final BookingMetrics metrics;
    private final ApplicationEventPublisher eventPublisher;
    private final TransactionTemplate readOnlyTx;
    private final TransactionTemplate writeTx;
    private final MockPaymentGateway paymentGateway;
    private final EntityManager entityManager;
    private final int maxSeats;
    private final Duration holdDuration;

    public BookingService(ShowRepository showRepository,
                          ShowSeatRepository showSeatRepository,
                          BookingRepository bookingRepository,
                          UserRepository userRepository,
                          OutboxWriter outboxWriter,
                          BookingMetrics metrics,
                          ApplicationEventPublisher eventPublisher,
                          PlatformTransactionManager txManager,
                          MockPaymentGateway paymentGateway,
                          EntityManager entityManager,
                          @Value("${cinereserve.booking.max-seats:6}") int maxSeats,
                          @Value("${cinereserve.booking.hold-minutes:10}") long holdMinutes) {
        this.showRepository = showRepository;
        this.showSeatRepository = showSeatRepository;
        this.bookingRepository = bookingRepository;
        this.userRepository = userRepository;
        this.outboxWriter = outboxWriter;
        this.metrics = metrics;
        this.eventPublisher = eventPublisher;
        this.writeTx = new TransactionTemplate(txManager);
        this.writeTx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        this.readOnlyTx = new TransactionTemplate(txManager);
        this.readOnlyTx.setReadOnly(true);
        this.paymentGateway = paymentGateway;
        this.entityManager = entityManager;
        this.maxSeats = maxSeats;
        this.holdDuration = Duration.ofMinutes(holdMinutes);
    }

    /**
     * Step 1 of buying tickets: HOLD all requested seats or none of them (all-or-nothing).
     * The seats become HELD for {@code hold-minutes}; the customer must pay before then (see {@link #pay}).
     * The whole method is ONE database transaction: if any exception escapes, everything rolls back.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public BookingDto hold(Long userId, BookingRequest request) {
        Instant now = Instant.now();

        // 1. Validate. distinct + sorted gives a stable lock order (prevents deadlocks).
        List<Long> seatIds = request.showSeatIds().stream().distinct().sorted().toList();
        if (seatIds.isEmpty() || seatIds.size() > maxSeats) {
            throw ApiException.badRequest("INVALID_SEAT_COUNT",
                    "You can book between 1 and " + maxSeats + " seats at a time");
        }

        Show show = showRepository.findById(request.showId())
                .orElseThrow(() -> ApiException.notFound("Show not found"));
        if (!show.getStartTime().isAfter(now)) {
            throw ApiException.conflict("SHOW_STARTED", "This show has already started");
        }

        // 2. Lock the seat rows. From here until commit nobody else can change them;
        //    competing buyers of the same seats WAIT on this line.
        List<ShowSeat> seats = showSeatRepository.lockSeats(show.getId(), seatIds);

        if (seats.size() != seatIds.size()) {
            throw ApiException.badRequest("INVALID_SEATS", "One or more seats do not belong to this show");
        }

        // 3. Re-check state AFTER taking the lock. If a competitor committed first, the seat is HELD/BOOKED now.
        //    A HELD seat whose hold ran out counts as free (isFreeAt), so a late expiry job never blocks anyone.
        List<String> unavailable = seats.stream()
                .filter(s -> !s.isFreeAt(now))
                .map(s -> s.getSeat().getLabel())
                .toList();
        if (!unavailable.isEmpty()) {
            log.info("Hold rejected for user {} on show {}: seats already taken {}",
                    userId, show.getId(), unavailable);
            throw new SeatUnavailableException(unavailable);
        }

        // Seats taken over from a hold that ran out: mark that old booking EXPIRED now.
        // (Its other seats stay HELD-but-free until the expiry job releases them.)
        seats.stream()
                .map(ShowSeat::getBooking)
                .filter(b -> b != null && b.getStatus() == BookingStatus.PENDING_PAYMENT)
                .distinct()
                .forEach(Booking::expire);

        // 4. Create the pending booking and hold the seats.
        User user = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.notFound("User not found"));
        List<String> labels = seats.stream().map(s -> s.getSeat().getLabel()).toList();
        // Each seat costs the show's price for its tier (STANDARD / PREMIUM / RECLINER).
        BigDecimal total = seats.stream()
                .map(s -> show.priceFor(s.getSeat().getTier()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        Booking booking = new Booking(newReference(), user, show, String.join(",", labels), total,
                now.plus(holdDuration));
        bookingRepository.save(booking);
        for (ShowSeat seat : seats) {
            seat.hold(booking);
        }
        seatsChanged(show.getId(), seats);

        log.info("Booking {} holds seats {} on show {} for user {} until {}",
                booking.getReference(), labels, show.getId(), userId, booking.getExpiresAt());
        return BookingDto.from(booking);
        // 5. Method returns -> Spring commits -> row locks are released -> waiting buyers continue
        //    (and find the seats HELD).
    }

    /**
     * Step 2: pay for a held booking with the mock gateway. On success the seats become BOOKED and the
     * booking CONFIRMED; a declined card leaves the hold in place so the customer can try another card.
     *
     * Deliberately NOT one transaction: a real card charge can take seconds, and holding seat row locks
     * that long would stall every other buyer of the show. So:
     *   1. short read-only check (is this still a payable hold?)
     *   2. charge the card - no transaction, no locks
     *   3. short transaction: lock seats, re-check, confirm + write the outbox event.
     *      If the hold was lost in the meantime (expired/cancelled/taken over), refund and say so.
     */
    public BookingDto pay(Long userId, Long bookingId, PaymentRequest payment) {
        Instant now = Instant.now();
        Booking snapshot = readOnlyTx.execute(status -> {
            Booking b = bookingRepository.findByIdAndUserId(bookingId, userId)
                    .orElseThrow(() -> ApiException.notFound("Booking not found"));
            checkPayable(b, null, now);
            return b;
        });
        if (cardExpired(payment.expiry(), now)) {
            throw ApiException.badRequest("CARD_EXPIRED", "That card has expired");
        }

        String paymentId;
        try {
            paymentId = paymentGateway.charge(snapshot.getTotalAmount(), payment.cardNumber(), snapshot.getReference());
        } catch (ApiException e) {
            if ("PAYMENT_DECLINED".equals(e.getCode())) {
                metrics.paymentDeclined();
            }
            throw e;
        }

        try {
            BookingDto confirmed = writeTx.execute(status -> confirmPaid(userId, bookingId, paymentId));
            metrics.paymentConfirmed();
            return confirmed;
        } catch (RuntimeException e) {
            // We took the money but could not give the seats (hold lost, or a database error): refund.
            paymentGateway.refund(paymentId, snapshot.getTotalAmount(), snapshot.getReference());
            metrics.paymentRefunded();
            throw e;
        }
    }

    private BookingDto confirmPaid(Long userId, Long bookingId, String paymentId) {
        Booking booking = bookingRepository.findByIdAndUserId(bookingId, userId)
                .orElseThrow(() -> ApiException.notFound("Booking not found"));

        // Lock the booking's seats first: the hold-taking code and the expiry job lock the same rows,
        // so after this line nobody can take these seats or expire this booking underneath us.
        List<ShowSeat> seats = showSeatRepository.lockByBooking(booking.getId());
        entityManager.refresh(booking); // re-read status now that we hold the locks
        Instant now = Instant.now();
        checkPayable(booking, seats, now);

        booking.confirm(paymentId, now);
        seats.forEach(ShowSeat::confirm);
        seatsChanged(booking.getShow().getId(), seats);

        Show show = booking.getShow();
        User user = booking.getUser();
        log.info("Booking {} confirmed for user {} on show {}: seats {}",
                booking.getReference(), userId, show.getId(), booking.getSeatLabels());

        // Same transaction as the booking change: the event exists if and only if the booking is CONFIRMED.
        outboxWriter.bookingConfirmed(new BookingConfirmedEvent(
                booking.getId(),
                booking.getReference(),
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                show.getMovie().getTitle(),
                show.getScreen().getTheatre().getName(),
                show.getStartTime(),
                List.of(booking.getSeatLabels().split(",")),
                booking.getTotalAmount(),
                now));

        return BookingDto.from(booking);
    }

    /** seats == null: quick check before charging; otherwise also verify the booking still owns every seat. */
    private static void checkPayable(Booking booking, List<ShowSeat> seats, Instant now) {
        switch (booking.getStatus()) {
            case CONFIRMED -> throw ApiException.conflict("ALREADY_PAID", "This booking is already paid");
            case CANCELLED -> throw ApiException.conflict("BOOKING_CANCELLED", "This booking was cancelled");
            case EXPIRED -> throw holdExpired();
            case PENDING_PAYMENT -> {
                // Fewer seats than booked = some were taken over by another buyer after the hold ran out.
                int booked = booking.getSeatLabels().split(",").length;
                if (!booking.isActiveHold(now) || (seats != null && seats.size() != booked)) {
                    throw holdExpired();
                }
            }
        }
    }

    /**
     * Releases the seats of one hold that ran out. Called by HoldExpiryJob, one booking per transaction.
     * Returns true if something was released.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public boolean expireHold(Long bookingId) {
        Booking booking = bookingRepository.findById(bookingId).orElse(null);
        if (booking == null) {
            return false;
        }
        List<ShowSeat> seats = showSeatRepository.lockByBooking(bookingId);
        entityManager.refresh(booking);
        // Paid or cancelled in the meantime, or (if the booking was already EXPIRED by a take-over) only seats to free.
        boolean pending = booking.getStatus() == BookingStatus.PENDING_PAYMENT;
        if (pending && booking.isActiveHold(Instant.now())) {
            return false;
        }
        if (!pending && booking.getStatus() != BookingStatus.EXPIRED) {
            return false;
        }
        seats.forEach(ShowSeat::release);
        seatsChanged(booking.getShow().getId(), seats);
        if (pending) {
            booking.expire();
            metrics.holdExpired();
            log.info("Hold {} expired; released seats {}", booking.getReference(), booking.getSeatLabels());
        }
        return true;
    }

    @Transactional(readOnly = true)
    public List<BookingDto> myBookings(Long userId) {
        return bookingRepository.findAllForUser(userId).stream().map(BookingDto::from).toList();
    }

    @Transactional(readOnly = true)
    public BookingDto getBooking(Long userId, Long bookingId) {
        return bookingRepository.findByIdAndUserId(bookingId, userId)
                .map(BookingDto::from)
                .orElseThrow(() -> ApiException.notFound("Booking not found"));
    }

    /** Cancels a confirmed booking, or gives up a hold before paying. Either way the seats become free. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public BookingDto cancel(Long userId, Long bookingId) {
        // Only the owner may cancel; for anyone else the booking "does not exist".
        Booking booking = bookingRepository.findByIdAndUserId(bookingId, userId)
                .orElseThrow(() -> ApiException.notFound("Booking not found"));

        List<ShowSeat> seats = showSeatRepository.lockByBooking(booking.getId());
        entityManager.refresh(booking);

        if (booking.getStatus() == BookingStatus.CANCELLED) {
            throw ApiException.conflict("ALREADY_CANCELLED", "This booking is already cancelled");
        }
        if (booking.getStatus() == BookingStatus.EXPIRED) {
            throw ApiException.conflict("HOLD_EXPIRED", "This hold has already expired");
        }
        if (!booking.getShow().getStartTime().isAfter(Instant.now())) {
            throw new ApiException(HttpStatus.CONFLICT, "SHOW_STARTED",
                    "The show has already started and can no longer be cancelled");
        }

        seats.forEach(ShowSeat::release);
        seatsChanged(booking.getShow().getId(), seats);
        booking.cancel();
        metrics.bookingCancelled();
        return BookingDto.from(booking);
    }

    /** Tells live seat maps (SSE) about the new statuses; delivered only after this transaction commits. */
    private void seatsChanged(Long showId, List<ShowSeat> seats) {
        if (!seats.isEmpty()) {
            eventPublisher.publishEvent(new SeatsChangedEvent(showId, seats.stream()
                    .map(s -> new SeatsChangedEvent.SeatChange(s.getId(), s.getStatus().name()))
                    .toList()));
        }
    }

    private static ApiException holdExpired() {
        return ApiException.conflict("HOLD_EXPIRED",
                "Your seat hold ran out before payment. Please choose your seats again.");
    }

    /** "MM/YY": a card is valid until the end of that month. */
    private static boolean cardExpired(String expiry, Instant now) {
        String[] parts = expiry.split("/");
        YearMonth card = YearMonth.of(2000 + Integer.parseInt(parts[1]), Integer.parseInt(parts[0]));
        return card.isBefore(YearMonth.from(now.atZone(ZoneOffset.UTC)));
    }

    private static String newReference() {
        StringBuilder sb = new StringBuilder("CR");
        for (int i = 0; i < 8; i++) {
            sb.append(REFERENCE_ALPHABET.charAt(RANDOM.nextInt(REFERENCE_ALPHABET.length())));
        }
        return sb.toString();
    }
}
