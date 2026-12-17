package com.cinereserve.config;

import com.cinereserve.catalog.AdminService;
import com.cinereserve.catalog.CatalogDtos.CreateShowRequest;
import com.cinereserve.catalog.Movie;
import com.cinereserve.catalog.MovieRepository;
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
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Fills an EMPTY database with demo data so the app is usable on first start:
 * two users, a few theatres in three cities, five movies and four days of shows.
 * Turn off with cinereserve.seed.enabled=false.
 */
@Component
@ConditionalOnProperty(name = "cinereserve.seed.enabled", havingValue = "true", matchIfMissing = true)
public class DataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    private static final LocalTime[] SLOTS = {
            LocalTime.of(10, 0), LocalTime.of(14, 0), LocalTime.of(18, 0), LocalTime.of(21, 30)};
    private static final int[] SLOT_PRICES = {150, 200, 280, 300};

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final MovieRepository movieRepository;
    private final TheatreRepository theatreRepository;
    private final ScreenRepository screenRepository;
    private final SeatRepository seatRepository;
    private final AdminService adminService;

    public DataSeeder(UserRepository userRepository, PasswordEncoder passwordEncoder,
                      MovieRepository movieRepository, TheatreRepository theatreRepository,
                      ScreenRepository screenRepository, SeatRepository seatRepository,
                      AdminService adminService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.movieRepository = movieRepository;
        this.theatreRepository = theatreRepository;
        this.screenRepository = screenRepository;
        this.seatRepository = seatRepository;
        this.adminService = adminService;
    }

    @Override
    public void run(ApplicationArguments args) {
        seedUsers();
        if (movieRepository.count() > 0) {
            return;
        }

        List<Movie> movies = movieRepository.saveAll(List.of(
                new Movie("Midnight on Platform 9", "A night guard at a Mumbai station notices the same stranger on every last train.", 128, "Hindi", "Thriller", 8.1),
                new Movie("The Last Monsoon", "Three generations of a coastal family face the storm that will change the village forever.", 142, "English", "Drama", 7.8),
                new Movie("Orbit Heist", "A crew of engineers plans the most daring robbery ever attempted, 400 km above the Earth.", 135, "English", "Sci-Fi", 8.4),
                new Movie("Chai & Chaos", "One wedding, two feuding families and a tea stall that knows every secret.", 118, "Hindi", "Comedy", 7.2),
                new Movie("Echoes of Hampi", "A young historian follows a trail of inscriptions through the ruins and into a legend.", 149, "Kannada", "Adventure", 8.0)));

        List<Screen> screens = new ArrayList<>();
        Theatre starlight = theatreRepository.save(new Theatre("Starlight Cinemas", "Mumbai", "Andheri West"));
        screens.add(createScreen(starlight, "Screen 1", 6, 8));
        screens.add(createScreen(starlight, "Screen 2", 5, 10));
        Theatre cinemax = theatreRepository.save(new Theatre("Cinemax Bandra", "Mumbai", "Linking Road, Bandra"));
        screens.add(createScreen(cinemax, "Audi 1", 6, 8));
        Theatre galaxy = theatreRepository.save(new Theatre("Galaxy Multiplex", "Bengaluru", "Koramangala"));
        screens.add(createScreen(galaxy, "Screen 1", 7, 10));
        Theatre orchid = theatreRepository.save(new Theatre("Orchid Cinema", "Pune", "Koregaon Park"));
        screens.add(createScreen(orchid, "Screen 1", 5, 8));

        int shows = 0;
        Instant earliest = Instant.now().plusSeconds(15 * 60);
        for (int day = 0; day < 4; day++) {
            LocalDate date = LocalDate.now(IST).plusDays(day);
            for (int s = 0; s < screens.size(); s++) {
                for (int slot = 0; slot < SLOTS.length; slot++) {
                    Instant start = LocalDateTime.of(date, SLOTS[slot]).atZone(IST).toInstant();
                    if (start.isBefore(earliest)) {
                        continue; // that time has already passed today
                    }
                    Movie movie = movies.get((s + slot + day) % movies.size());
                    adminService.scheduleShow(new CreateShowRequest(
                            movie.getId(), screens.get(s).getId(), start, BigDecimal.valueOf(SLOT_PRICES[slot])));
                    shows++;
                }
            }
        }
        log.info("Demo data created: {} movies, {} theatres, {} screens, {} shows. "
                        + "Logins: admin@cinereserve.com / admin123  and  demo@cinereserve.com / demo123",
                movies.size(), 4, screens.size(), shows);
    }

    private void seedUsers() {
        if (!userRepository.existsByEmail("admin@cinereserve.com")) {
            userRepository.save(new User("admin@cinereserve.com", passwordEncoder.encode("admin123"),
                    "Admin", Role.ADMIN));
        }
        if (!userRepository.existsByEmail("demo@cinereserve.com")) {
            userRepository.save(new User("demo@cinereserve.com", passwordEncoder.encode("demo123"),
                    "Demo User", Role.USER));
        }
    }

    /** Creates a screen plus its physical seats: rows A, B, C... with numbers 1..seatsPerRow. */
    private Screen createScreen(Theatre theatre, String name, int rows, int seatsPerRow) {
        Screen screen = screenRepository.save(new Screen(theatre, name, rows, seatsPerRow));
        List<Seat> seats = new ArrayList<>();
        for (int r = 0; r < rows; r++) {
            String rowLabel = String.valueOf((char) ('A' + r));
            for (int n = 1; n <= seatsPerRow; n++) {
                seats.add(new Seat(screen, rowLabel, n));
            }
        }
        seatRepository.saveAll(seats);
        return screen;
    }
}
