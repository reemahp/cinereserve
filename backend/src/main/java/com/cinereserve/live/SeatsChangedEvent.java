package com.cinereserve.live;

import java.util.List;

/**
 * "These seats of this show changed status". Published inside the booking transaction; the
 * broadcaster only forwards it to browsers AFTER the commit (so nobody sees a change that rolled back).
 */
public record SeatsChangedEvent(Long showId, List<SeatChange> seats) {

    public record SeatChange(Long id, String status) {
    }
}
