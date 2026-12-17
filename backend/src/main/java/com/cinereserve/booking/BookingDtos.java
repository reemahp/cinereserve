package com.cinereserve.booking;

import com.cinereserve.catalog.Show;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;

public final class BookingDtos {

    private BookingDtos() {
    }

    /** showSeatIds are ids of ShowSeat rows (taken from the seat map), not physical seat ids. */
    public record BookingRequest(
            @NotNull Long showId,
            @NotEmpty List<@NotNull Long> showSeatIds) {
    }

    public record BookingDto(
            Long id,
            String reference,
            String status,
            Long showId,
            String movieTitle,
            String theatreName,
            String screenName,
            Instant startTime,
            List<String> seats,
            BigDecimal totalAmount,
            Instant createdAt) {

        /** Must be called while the transaction is open (it touches lazy relations). */
        public static BookingDto from(Booking b) {
            Show show = b.getShow();
            return new BookingDto(
                    b.getId(),
                    b.getReference(),
                    b.getStatus().name(),
                    show.getId(),
                    show.getMovie().getTitle(),
                    show.getScreen().getTheatre().getName(),
                    show.getScreen().getName(),
                    show.getStartTime(),
                    Arrays.asList(b.getSeatLabels().split(",")),
                    b.getTotalAmount(),
                    b.getCreatedAt());
        }
    }
}
