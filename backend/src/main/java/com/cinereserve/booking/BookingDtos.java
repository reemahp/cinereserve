package com.cinereserve.booking;

import com.cinereserve.catalog.Show;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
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

    /**
     * Mock card details. Validated, sent to MockPaymentGateway and then forgotten: nothing here is stored.
     * expiry is "MM/YY".
     */
    public record PaymentRequest(
            @NotBlank String cardHolder,
            @NotBlank String cardNumber,
            @NotBlank @Pattern(regexp = "(0[1-9]|1[0-2])/\\d{2}", message = "must look like MM/YY") String expiry,
            @NotBlank @Pattern(regexp = "\\d{3,4}", message = "must be 3 or 4 digits") String cvv) {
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
            Instant createdAt,
            Instant expiresAt,
            String paymentReference) {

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
                    b.getCreatedAt(),
                    b.getStatus() == BookingStatus.PENDING_PAYMENT ? b.getExpiresAt() : null,
                    b.getPaymentReference());
        }
    }
}
