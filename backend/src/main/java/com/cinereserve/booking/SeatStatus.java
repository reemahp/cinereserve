package com.cinereserve.booking;

public enum SeatStatus {
    AVAILABLE,
    /** Reserved for a few minutes while its booking waits for payment (see Booking.expiresAt). */
    HELD,
    BOOKED
}
