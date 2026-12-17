package com.cinereserve.catalog;

import com.cinereserve.booking.ShowSeat;
import com.cinereserve.booking.ShowSeatRepository;
import com.cinereserve.catalog.CatalogDtos.CreateMovieRequest;
import com.cinereserve.catalog.CatalogDtos.CreateShowRequest;
import com.cinereserve.catalog.CatalogDtos.MovieDto;
import com.cinereserve.catalog.CatalogDtos.ShowDto;
import com.cinereserve.common.ApiException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Write operations for administrators: add movies and schedule shows. */
@Service
public class AdminService {

    /** Minutes needed between two shows on the same screen (cleaning, ads). */
    private static final int TURNAROUND_MINUTES = 15;

    private final MovieRepository movieRepository;
    private final ScreenRepository screenRepository;
    private final SeatRepository seatRepository;
    private final ShowRepository showRepository;
    private final ShowSeatRepository showSeatRepository;

    public AdminService(MovieRepository movieRepository,
                        ScreenRepository screenRepository,
                        SeatRepository seatRepository,
                        ShowRepository showRepository,
                        ShowSeatRepository showSeatRepository) {
        this.movieRepository = movieRepository;
        this.screenRepository = screenRepository;
        this.seatRepository = seatRepository;
        this.showRepository = showRepository;
        this.showSeatRepository = showSeatRepository;
    }

    @Transactional
    public MovieDto createMovie(CreateMovieRequest r) {
        Movie movie = new Movie(r.title().trim(), r.description(), r.durationMinutes(),
                r.language(), r.genre(), r.rating());
        return MovieDto.from(movieRepository.save(movie));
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

        Show show = showRepository.save(new Show(movie, screen, r.startTime(), end, r.price()));

        List<ShowSeat> inventory = new ArrayList<>();
        for (Seat seat : seatRepository.findByScreenIdOrderByRowLabelAscSeatNumberAsc(screen.getId())) {
            inventory.add(new ShowSeat(show, seat));
        }
        showSeatRepository.saveAll(inventory);

        return ShowDto.from(show, inventory.size());
    }
}
