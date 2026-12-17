package com.cinereserve.common;

import java.util.List;
import org.springframework.http.HttpStatus;

/** Thrown when at least one requested seat is already booked. details = the seat labels that failed. */
public class SeatUnavailableException extends ApiException {

    public SeatUnavailableException(List<String> unavailableSeatLabels) {
        super(HttpStatus.CONFLICT, "SEAT_UNAVAILABLE",
                "Some of the selected seats are no longer available", unavailableSeatLabels);
    }
}
