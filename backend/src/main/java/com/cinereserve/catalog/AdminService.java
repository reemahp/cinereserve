package com.cinereserve.catalog;

import com.cinereserve.booking.BookingRepository;
import com.cinereserve.booking.ShowSeat;
import com.cinereserve.booking.ShowSeatRepository;
import com.cinereserve.catalog.CatalogDtos.CreateMovieRequest;
import com.cinereserve.catalog.CatalogDtos.CreateScreenRequest;
import com.cinereserve.catalog.CatalogDtos.CreateShowRequest;
import com.cinereserve.catalog.CatalogDtos.CreateTheatreRequest;
import com.cinereserve.catalog.CatalogDtos.MovieDto;
import com.cinereserve.catalog.CatalogDtos.ScreenDto;
import com.cinereserve.catalog.CatalogDtos.ShowDto;
import com.cinereserve.catalog.CatalogDtos.TheatreDto;
import com.cinereserve.common.ApiException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Write operations for administrators: movies, theatres, screens and shows. */
@Service
public class AdminService {

    /** Minutes needed between two shows on the same screen (cleaning, ads). */
    private static final int TURNAROUND_MINUTES = 15;
    private static final BigDecimal PREMIUM_FACTOR = new BigDecimal("1.5");
    private static final BigDecimal RECLINER_FACTOR = new BigDecimal("2");

    private final MovieRepository movieRepository;
    private final TheatreRepository theatreRepository;
    private final ScreenRepository screenRepository;
    private final SeatRepository seatRepository;
    private final ShowRepository showRepository;
    private final ShowSeatRepository showSeatRepository;
    private final BookingRepository bookingRepository;
    private final CatalogService catalogService;

    public AdminService(MovieRepository movieRepository,
                        TheatreRepository theatreRepository,
                        ScreenRepository screenRepository,
                        SeatRepository seatRepository,
                        ShowRepository showRepository,
                        ShowSeatRepository showSeatRepository,
                        BookingRepository bookingRepository,
                        CatalogService catalogService) {
        this.movieRepository = movieRepository;
        this.theatreRepository = theatreRepository;
        this.screenRepository = screenRepository;
        this.seatRepository = seatRepository;
        this.showRepository = showRepository;
        this.showSeatRepository = showSeatRepository;
        this.bookingRepository = bookingRepository;
        this.catalogService = catalogService;
    }

    // ------------------------------------------------------------------ movies

    /** All movies, also those without upcoming shows (the public list hides those). */
    @Transactional(readOnly = true)
    public List<MovieDto> allMovies() {
        return movieRepository.findAll(Sort.by("title")).stream().map(MovieDto::from).toList();
    }

    @Transactional
    public MovieDto createMovie(CreateMovieRequest r) {
        Movie movie = new Movie(r.title().trim(), r.description(), r.durationMinutes(),
                r.language(), r.genre(), r.rating());
        return MovieDto.from(movieRepository.save(movie));
    }

    /** Changing the duration does not move shows that are already scheduled. */
    @Transactional
    public MovieDto updateMovie(Long id, CreateMovieRequest r) {
        Movie movie = movieRepository.findById(id).orElseThrow(() -> ApiException.notFound("Movie not found"));
        movie.update(r.title().trim(), r.description(), r.durationMinutes(), r.language(), r.genre(), r.rating());
        return MovieDto.from(movie);
    }

    // ------------------------------------------------------------------ theatres & screens

    @Transactional
    public TheatreDto createTheatre(CreateTheatreRequest r) {
        Theatre t = theatreRepository.save(new Theatre(r.name().trim(), r.city().trim(), r.address()));
        return new TheatreDto(t.getId(), t.getName(), t.getCity(), t.getAddress(), List.of());
    }

    /** Creates the screen and its physical seats; the back rows get the PREMIUM / RECLINER tiers. */
    @Transactional
    public ScreenDto createScreen(Long theatreId, CreateScreenRequest r) {
        Theatre theatre = theatreRepository.findById(theatreId)
                .orElseThrow(() -> ApiException.notFound("Theatre not found"));
        if (r.premiumRows() + r.reclinerRows() > r.rows()) {
            throw ApiException.badRequest("INVALID_LAYOUT", "premiumRows + reclinerRows cannot exceed rows");
        }
        Screen screen = screenRepository.save(new Screen(theatre, r.name().trim(), r.rows(), r.seatsPerRow()));
        List<Seat> seats = new ArrayList<>();
        for (int row = 0; row < r.rows(); row++) {
            String rowLabel = String.valueOf((char) ('A' + row));
            int fromBack = r.rows() - row; // 1 = last row
            SeatTier tier = fromBack <= r.reclinerRows() ? SeatTier.RECLINER
                    : fromBack <= r.reclinerRows() + r.premiumRows() ? SeatTier.PREMIUM
                    : SeatTier.STANDARD;
            for (int n = 1; n <= r.seatsPerRow(); n++) {
                seats.add(new Seat(screen, rowLabel, n, tier));
            }
        }
        seatRepository.saveAll(seats);
        return new ScreenDto(screen.getId(), screen.getName(), screen.getRowsCount(), screen.getSeatsPerRow());
    }

    // ------------------------------------------------------------------ shows

    /** Upcoming shows of the next {@code days} days, all theatres, with free-seat counts. */
    @Transactional(readOnly = true)
    public List<ShowDto> upcomingShows(int days) {
        Instant now = Instant.now();
        List<Show> shows = showRepository.findAllBetween(now, now.plus(Duration.ofDays(days)));
        Map<Long, Integer> free = catalogService.freeSeatCounts(shows);
        return shows.stream().map(s -> ShowDto.from(s, free.getOrDefault(s.getId(), 0))).toList();
    }

    /**
     * Schedules a show and creates its seat inventory (one ShowSeat per physical seat).
     * The screen row is locked first so two simultaneous requests cannot create overlapping shows.
     */
    @Transactional
    public ShowDto scheduleShow(CreateShowRequest r) {
        Movie movie = movieRepository.findById(r.movieId())
                .orElseThrow(() -> ApiException.notFound("Movie not found"));
        Screen screen = screenRepository.findByIdForUpdate(r.screenId())
                .orElseThrow(() -> ApiException.notFound("Screen not found"));
        if (!r.startTime().isAfter(Instant.now())) {
            throw ApiException.badRequest("SHOW_IN_PAST", "A show must start in the future");
        }
        Instant end = r.startTime().plus(Duration.ofMinutes(movie.getDurationMinutes() + TURNAROUND_MINUTES));
        if (showRepository.countOverlapping(screen.getId(), r.startTime(), end) > 0) {
            throw ApiException.conflict("SCREEN_BUSY", "Another show already uses this screen at that time");
        }

        BigDecimal standard = r.price().setScale(2, RoundingMode.HALF_UP);
        BigDecimal premium = r.premiumPrice() != null ? r.premiumPrice()
                : standard.multiply(PREMIUM_FACTOR);
        BigDecimal recliner = r.reclinerPrice() != null ? r.reclinerPrice()
                : standard.multiply(RECLINER_FACTOR);
        Show show = showRepository.save(new Show(movie, screen, r.startTime(), end, standard,
                premium.setScale(2, RoundingMode.HALF_UP), recliner.setScale(2, RoundingMode.HALF_UP)));

        List<ShowSeat> inventory = new ArrayList<>();
        for (Seat seat : seatRepository.findByScreenIdOrderByRowLabelAscSeatNumberAsc(screen.getId())) {
            inventory.add(new ShowSeat(show, seat));
        }
        showSeatRepository.saveAll(inventory);
        return ShowDto.from(show, inventory.size());
    }

    /**
     * Removes a show that nobody has booked (or tried to book). Shows with any booking history are
     * kept, so customers' booking records stay intact; cancel those bookings first in a real system.
     */
    @Transactional
    public void deleteShow(Long showId) {
        Show show = showRepository.findById(showId).orElseThrow(() -> ApiException.notFound("Show not found"));
        if (bookingRepository.countByShowId(showId) > 0) {
            throw ApiException.conflict("SHOW_HAS_BOOKINGS",
                    "This show already has bookings and cannot be deleted");
        }
        showSeatRepository.deleteByShowId(showId);
        showRepository.delete(show);
    }
}
