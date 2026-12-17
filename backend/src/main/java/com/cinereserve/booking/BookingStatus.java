package com.cinereserve.booking;

/**
 * Life cycle of a booking:
 * <pre>
 *   PENDING_PAYMENT --pay()--------> CONFIRMED --cancel()--> CANCELLED
 *        |  \--cancel()-----------> CANCELLED
 *        \---hold ran out---------> EXPIRED
 * </pre>
 */
public enum BookingStatus {
    PENDING_PAYMENT,
    CONFIRMED,
    CANCELLED,
    EXPIRED
}
