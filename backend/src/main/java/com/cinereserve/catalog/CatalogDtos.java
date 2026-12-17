package com.cinereserve.catalog;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public final class CatalogDtos {

    private CatalogDtos() {
    }

    public record MovieDto(Long id, String title, String description, int durationMinutes,
                           String language, String genre, Double rating) {
        public static MovieDto from(Movie m) {
            return new MovieDto(m.getId(), m.getTitle(), m.getDescription(), m.getDurationMinutes(),
                    m.getLanguage(), m.getGenre(), m.getRating());
        }
    }

    public record ScreenDto(Long id, String name, int rows, int seatsPerRow) {
    }

    public record TheatreDto(Long id, String name, String city, String address, List<ScreenDto> screens) {
    }

    /** A show with everything the UI needs to display it. freeSeats = seats still AVAILABLE. */
    public record ShowDto(Long id, Long movieId, String movieTitle,
                          Instant startTime, Instant endTime, BigDecimal price,
                          Long screenId, String screenName,
                          Long theatreId, String theatreName, String city,
                          int totalSeats, int freeSeats) {
        /** Needs movie, screen and theatre loaded (the repository queries use join fetch). */
        public static ShowDto from(Show s, int freeSeats) {
            Screen sc = s.getScreen();
            Theatre t = sc.getTheatre();
            return new ShowDto(s.getId(), s.getMovie().getId(), s.getMovie().getTitle(),
                    s.getStartTime(), s.getEndTime(), s.getPrice(),
                    sc.getId(), sc.getName(),
                    t.getId(), t.getName(), t.getCity(),
                    sc.getRowsCount() * sc.getSeatsPerRow(), freeSeats);
        }
    }

    /** id = ShowSeat id: this is the id the client sends back when booking. */
    public record SeatDto(Long id, String label, String row, int number, String status) {
    }

    public record SeatMapDto(ShowDto show, List<SeatDto> seats) {
    }

    // ---------- admin requests ----------

    public record CreateMovieRequest(
            @NotBlank @Size(max = 200) String title,
            @Size(max = 1000) String description,
            @Min(1) @Max(600) int durationMinutes,
            @Size(max = 50) String language,
            @Size(max = 50) String genre,
            @DecimalMin("0.0") @Max(10) Double rating) {
    }

    public record CreateShowRequest(
            @NotNull Long movieId,
            @NotNull Long screenId,
            @NotNull Instant startTime,
            @NotNull @DecimalMin("0.0") BigDecimal price) {
    }
}
