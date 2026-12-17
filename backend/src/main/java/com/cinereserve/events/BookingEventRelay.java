package com.cinereserve.events;

import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Bridges "something happened inside the booking transaction" to "tell the outside world".
 * AFTER_COMMIT means this method runs only if the database commit succeeded, so we never announce a
 * booking that was rolled back.
 */
@Component
public class BookingEventRelay {

    private final BookingEventPublisher publisher;

    public BookingEventRelay(BookingEventPublisher publisher) {
        this.publisher = publisher;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onBookingConfirmed(BookingConfirmedEvent event) {
        publisher.publish(event);
    }
}
