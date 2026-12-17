package com.cinereserve.booking;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ShowSeatRepository extends JpaRepository<ShowSeat, Long> {

    /**
     * THE KEY QUERY. PESSIMISTIC_WRITE makes Hibernate append "FOR UPDATE", so the database locks
     * exactly these rows until our transaction ends. Anyone else asking for the same rows waits here.
     *
     * "order by ss.id" is not decoration: every transaction locks rows in the same (ascending) order,
     * which makes deadlocks between overlapping multi-seat bookings impossible.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select ss from ShowSeat ss where ss.show.id = :showId and ss.id in :ids order by ss.id")
    List<ShowSeat> lockSeats(@Param("showId") Long showId, @Param("ids") Collection<Long> ids);

    /** Locks every seat that belongs to a booking (used when cancelling). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select ss from ShowSeat ss where ss.booking.id = :bookingId order by ss.id")
    List<ShowSeat> lockByBooking(@Param("bookingId") Long bookingId);

    /** Seat map for one show, with the physical seat loaded in the same query. */
    @Query("select ss from ShowSeat ss join fetch ss.seat where ss.show.id = :showId order by ss.id")
    List<ShowSeat> findSeatMap(@Param("showId") Long showId);

    /** Rows of [showId, freeSeatCount] for many shows at once. */
    @Query("select ss.show.id, count(ss) from ShowSeat ss "
            + "where ss.show.id in :showIds and ss.status = com.cinereserve.booking.SeatStatus.AVAILABLE "
            + "group by ss.show.id")
    List<Object[]> countAvailableByShowIds(@Param("showIds") Collection<Long> showIds);

    long countByShowIdAndStatus(Long showId, SeatStatus status);

    @Modifying
    @Query("delete from ShowSeat ss where ss.show.id = :showId")
    void deleteByShowId(@Param("showId") Long showId);
}
