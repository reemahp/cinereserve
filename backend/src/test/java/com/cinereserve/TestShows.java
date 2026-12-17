package com.cinereserve;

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
import org.springframework.stereotype.Component;

/** Creates a fresh show (2 rows x 5 seats, price 200) and users, so tests never share data. */
@Component
class TestShows {

    record Fixture(Long showId, List<Long> showSeatIds, List<Long> userIds) {
    }

    private final AdminService adminService;
    private final TheatreRepository theatreRepository;
    private final ScreenRepository screenRepository;
    private final SeatRepository seatRepository;
    private final ShowSeatRepository showSeatRepository;
    private final UserRepository userRepository;

    TestShows(AdminService adminService, TheatreRepository theatreRepository, ScreenRepository screenRepository,
              SeatRepository seatRepository, ShowSeatRepository showSeatRepository, UserRepository userRepository) {
        this.adminService = adminService;
        this.theatreRepository = theatreRepository;
        this.screenRepository = screenRepository;
        this.seatRepository = seatRepository;
        this.showSeatRepository = showSeatRepository;
        this.userRepository = userRepository;
    }

    Fixture create(int users) {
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
        Long showId = adminService.scheduleShow(new CreateShowRequest(
                movieId, screen.getId(), Instant.now().plus(1, ChronoUnit.DAYS), BigDecimal.valueOf(200))).id();

        List<Long> showSeatIds = showSeatRepository.findSeatMap(showId).stream().map(ShowSeat::getId).sorted().toList();

        List<Long> userIds = new ArrayList<>();
        String unique = String.valueOf(System.nanoTime());
        for (int i = 0; i < users; i++) {
            User u = userRepository.save(new User("user" + i + "-" + unique + "@test.com", "x", "User " + i, Role.USER));
            userIds.add(u.getId());
        }
        return new Fixture(showId, showSeatIds, userIds);
    }
}
