package com.cinereserve.catalog;

import com.cinereserve.booking.ShowSeat;
import com.cinereserve.booking.ShowSeatRepository;
import com.cinereserve.catalog.CatalogDtos.MovieDto;
import com.cinereserve.catalog.CatalogDtos.ScreenDto;
import com.cinereserve.catalog.CatalogDtos.SeatDto;
import com.cinereserve.catalog.CatalogDtos.SeatMapDto;
import com.cinereserve.catalog.CatalogDtos.ShowDto;
import com.cinereserve.catalog.CatalogDtos.TheatreDto;
import com.cinereserve.common.ApiException;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read-only browsing: cities, theatres, movies, shows and seat maps. */
@Service
@Transactional(readOnly = true)
public class CatalogService {

    private final MovieRepository movieRepository;
    private final TheatreRepository theatreRepository;
    private final ScreenRepository screenRepository;
    private final ShowRepository showRepository;
    private final ShowSeatRepository showSeatRepository;

    public CatalogService(MovieRepository movieRepository,
                          TheatreRepository theatreRepository,
                          ScreenRepository screenRepository,
                          ShowRepository showRepository,
                          ShowSeatRepository showSeatRepository) {
        this.movieRepository = movieRepository;
        this.theatreRepository = theatreRepository;
        this.screenRepository = screenRepository;
        this.showRepository = showRepository;
        this.showSeatRepository = showSeatRepository;
    }

    public List<String> cities() {
        return theatreRepository.findAllCities();
    }

    public List<TheatreDto> theatres() {
        Map<Long, List<ScreenDto>> screensByTheatre = screenRepository.findAllWithTheatre().stream()
                .collect(Collectors.groupingBy(s -> s.getTheatre().getId(),
                        Collectors.mapping(s -> new ScreenDto(s.getId(), s.getName(), s.getRowsCount(),
                                s.getSeatsPerRow()), Collectors.toList())));
        return theatreRepository.findAll().stream()
                .map(t -> new TheatreDto(t.getId(), t.getName(), t.getCity(), t.getAddress(),
                        screensByTheatre.getOrDefault(t.getId(), List.of())))
                .toList();
    }

    /** Movies with at least one upcoming show. city and q are optional filters. */
    public List<MovieDto> movies(String city, String q) {
        Instant now = Instant.now();
        List<Movie> movies = isBlank(city)
                ? movieRepository.findNowShowing(now)
                : movieRepository.findNowShowingInCity(now, city.trim());
        String needle = isBlank(q) ? null : q.trim().toLowerCase(Locale.ROOT);
        return movies.stream()
                .filter(m -> needle == null || m.getTitle().toLowerCase(Locale.ROOT).contains(needle))
                .map(MovieDto::from)
                .toList();
    }

    public MovieDto movie(Long id) {
        return movieRepository.findById(id)
                .map(MovieDto::from)
                .orElseThrow(() -> ApiException.notFound("Movie not found"));
    }

    public List<ShowDto> showsForMovie(Long movieId, String city) {
        if (!movieRepository.existsById(movieId)) {
            throw ApiException.notFound("Movie not found");
        }
        Instant now = Instant.now();
        List<Show> shows = isBlank(city)
                ? showRepository.findUpcomingByMovie(movieId, now)
                : showRepository.findUpcomingByMovieAndCity(movieId, city.trim(), now);
        Map<Long, Integer> free = freeSeatCounts(shows);
        return shows.stream().map(s -> ShowDto.from(s, free.getOrDefault(s.getId(), 0))).toList();
    }

    public SeatMapDto seatMap(Long showId) {
        Show show = showRepository.findByIdWithDetails(showId)
                .orElseThrow(() -> ApiException.notFound("Show not found"));
        List<ShowSeat> showSeats = showSeatRepository.findSeatMap(showId);
        Instant now = Instant.now();
        int free = (int) showSeats.stream().filter(ss -> ss.isFreeAt(now)).count();
        // A hold that ran out is shown as AVAILABLE straight away, even before the expiry job tidies it up.
        List<SeatDto> seats = showSeats.stream()
                .map(ss -> new SeatDto(ss.getId(), ss.getSeat().getLabel(), ss.getSeat().getRowLabel(),
                        ss.getSeat().getSeatNumber(), ss.visibleStatusAt(now).name(),
                        ss.getSeat().getTier().name(), show.priceFor(ss.getSeat().getTier())))
                .toList();
        return new SeatMapDto(ShowDto.from(show, free), seats);
    }

    Map<Long, Integer> freeSeatCounts(List<Show> shows) {
        Map<Long, Integer> result = new HashMap<>();
        if (shows.isEmpty()) {
            return result;
        }
        List<Long> ids = shows.stream().map(Show::getId).toList();
        for (Object[] row : showSeatRepository.countAvailableByShowIds(ids)) {
            result.put(((Number) row[0]).longValue(), ((Number) row[1]).intValue());
        }
        return result;
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
