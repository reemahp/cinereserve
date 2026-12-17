package com.cinereserve.booking;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BookingRepository extends JpaRepository<Booking, Long> {

    @Query("select b from Booking b "
            + "join fetch b.show s join fetch s.movie join fetch s.screen sc join fetch sc.theatre "
            + "where b.user.id = :userId order by b.createdAt desc")
    List<Booking> findAllForUser(@Param("userId") Long userId);

    Optional<Booking> findByIdAndUserId(Long id, Long userId);

    long countByShowId(Long showId);

    long countByShowIdAndStatus(Long showId, BookingStatus status);

    /**
     * Bookings that still have HELD seats but no longer own them: the hold ran out, or the booking was
     * already marked EXPIRED when another buyer took over some of its seats.
     */
    @Query("select distinct ss.booking.id from ShowSeat ss "
            + "where ss.status = com.cinereserve.booking.SeatStatus.HELD "
            + "and (ss.booking.status <> com.cinereserve.booking.BookingStatus.PENDING_PAYMENT "
            + "or ss.booking.expiresAt <= :now)")
    List<Long> findExpiredHoldIds(@Param("now") Instant now, Pageable page);
}
