package com.cinereserve;

import static org.assertj.core.api.Assertions.assertThat;

import com.cinereserve.booking.BookingDtos.BookingRequest;
import com.cinereserve.booking.BookingRepository;
import com.cinereserve.booking.BookingService;
import com.cinereserve.booking.SeatStatus;
import com.cinereserve.booking.ShowSeat;
import com.cinereserve.booking.ShowSeatRepository;
import com.cinereserve.catalog.AdminService;
import com.cinereserve.catalog.CatalogDtos.CreateMovieRequest;
import com.cinereserve.catalog.CatalogDtos.CreateShowRequest;
import com.cinereserve.catalog.Screen;
import com.cinereserve.catalog.ScreenRepository;
import com.cinereserve.catalog.Seat;
import com.cinereserve.catalog.SeatRepository;
import com.cinereserve.catalog.Theatre;
import com.cinereserve.catalog.TheatreRepository;
import com.cinereserve.user.Role;
import com.cinereserve.user.User;
import com.cinereserve.user.UserRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * Proves the most important promise of the app: a seat is never sold twice.
 * Since v0.2 the race is for the HOLD (step 1 of buying); whoever wins the hold is the only one who can pay.
 * Each test fires many threads at the same moment (a CountDownLatch is the starting gun) and
 * counts winners and losers. Run with:  mvn test
 */
@SpringBootTest(properties = {"cinereserve.seed.enabled=false", "cinereserve.booking.expiry-job-enabled=false"})
public class ConcurrentBookingTest {

    @Autowired BookingService bookingService;
    @Autowired BookingRepository bookingRepository;
    @Autowired ShowSeatRepository showSeatRepository;
    @Autowired AdminService adminService;
    @Autowired TheatreRepository theatreRepository;
    @Autowired ScreenRepository screenRepository;
    @Autowired SeatRepository seatRepository;
    @Autowired UserRepository userRepository;

    private Long showId;
    private List<Long> showSeatIds;   // ids of the 10 seats of the show, ascending
    private List<Long> userIds;       // 20 distinct users

    @BeforeEach
    void setUp() {
        // A fresh theatre / screen / movie / show for every test, so tests do not disturb each other.
        Theatre theatre = theatreRepository.save(new Theatre("Test Theatre", "Testville", "1 Test Road"));
        Screen screen = screenRepository.save(new Screen(theatre, "Test Screen", 2, 5));
        List<Seat> seats = new ArrayList<>();
        for (String row : List.of("A", "B")) {
            for (int n = 1; n <= 5; n++) {
                seats.add(new Seat(screen, row, n));
            }
        }
        seatRepository.saveAll(seats);

        Long movieId = adminService.createMovie(
                new CreateMovieRequest("Test Movie", "desc", 100, "English", "Drama", 7.0)).id();
        showId = adminService.scheduleShow(new CreateShowRequest(
                movieId, screen.getId(), Instant.now().plus(1, ChronoUnit.DAYS), BigDecimal.valueOf(200))).id();

        showSeatIds = showSeatRepository.findSeatMap(showId).stream().map(ShowSeat::getId).sorted().toList();

        userIds = new ArrayList<>();
        String unique = String.valueOf(System.nanoTime());
        for (int i = 0; i < 20; i++) {
            User u = userRepository.save(new User("user" + i + "-" + unique + "@test.com", "x", "User " + i, Role.USER));
            userIds.add(u.getId());
        }
    }

    @Test
    void twentyBuyersRaceForOneSeat_exactlyOneWins() throws Exception {
        Long seat = showSeatIds.get(0);

        Result result = race(20, i -> new BookingRequest(showId, List.of(seat)));

        assertThat(result.unexpected).as("unexpected errors").isEmpty();
        assertThat(result.success).as("successful bookings").isEqualTo(1);
        assertThat(result.conflicts).as("rejected bookings").isEqualTo(19);
        assertThat(bookingRepository.countByShowId(showId)).isEqualTo(1);
        assertThat(showSeatRepository.findById(seat).orElseThrow().getStatus()).isEqualTo(SeatStatus.HELD);
    }

    @Test
    void buyersOfDifferentSeats_allSucceedInParallel() throws Exception {
        // 10 buyers, 10 different seats: no reason for anyone to fail.
        Result result = race(10, i -> new BookingRequest(showId, List.of(showSeatIds.get(i))));

        assertThat(result.unexpected).isEmpty();
        assertThat(result.success).isEqualTo(10);
        assertThat(result.conflicts).isZero();
        assertThat(showSeatRepository.countByShowIdAndStatus(showId, SeatStatus.AVAILABLE)).isZero();
    }

    @Test
    void oppositeSeatOrder_noDeadlock_oneWins() throws Exception {
        Long first = showSeatIds.get(0);
        Long second = showSeatIds.get(1);

        // Even buyers ask for [first, second], odd buyers for [second, first]. Without ordered locking
        // this pattern can deadlock. Exactly one buyer must win.
        Result result = race(8, i -> new BookingRequest(showId,
                i % 2 == 0 ? List.of(first, second) : List.of(second, first)));

        assertThat(result.unexpected).isEmpty();
        assertThat(result.success).isEqualTo(1);
        assertThat(result.conflicts).isEqualTo(7);
        assertThat(bookingRepository.countByShowId(showId)).isEqualTo(1);
    }

    // ---------------------------------------------------------------- helpers

    private interface RequestFactory {
        BookingRequest forBuyer(int index);
    }

    private static final class Result {
        final AtomicInteger successCounter = new AtomicInteger();
        final AtomicInteger conflictCounter = new AtomicInteger();
        final List<String> unexpected = java.util.Collections.synchronizedList(new ArrayList<>());
        int success;
        int conflicts;
    }

    /** Starts n threads, holds them at a gate, releases them together and tallies the outcomes. */
    private Result race(int buyers, RequestFactory factory) throws Exception {
        Result result = new Result();
        ExecutorService pool = Executors.newFixedThreadPool(buyers);
        CountDownLatch ready = new CountDownLatch(buyers);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();

        for (int i = 0; i < buyers; i++) {
            final int index = i;
            Callable<Void> task = () -> {
                ready.countDown();
                go.await();                                   // all threads wait here ...
                try {
                    bookingService.hold(userIds.get(index), factory.forBuyer(index));
                    result.successCounter.incrementAndGet();
                } catch (com.cinereserve.common.ApiException e) {
                    if (e.getStatus().value() == 409) {
                        result.conflictCounter.incrementAndGet();
                    } else {
                        result.unexpected.add(e.getCode());
                    }
                } catch (org.springframework.dao.ConcurrencyFailureException e) {
                    result.conflictCounter.incrementAndGet(); // safety-net path (@Version / lock timeout)
                } catch (Exception e) {
                    result.unexpected.add(e.toString());
                }
                return null;
            };
            futures.add(pool.submit(task));
        }

        ready.await(10, TimeUnit.SECONDS);
        go.countDown();                                       // ... and start at the same instant
        for (Future<?> f : futures) {
            f.get(60, TimeUnit.SECONDS);
        }
        pool.shutdown();

        result.success = result.successCounter.get();
        result.conflicts = result.conflictCounter.get();
        return result;
    }
}
