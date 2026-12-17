package com.cinereserve.catalog;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ShowRepository extends JpaRepository<Show, Long> {

    // "join fetch" loads the movie, screen and theatre in the SAME query (avoids the N+1 problem).

    @Query("select s from Show s join fetch s.movie join fetch s.screen sc join fetch sc.theatre "
            + "where s.movie.id = :movieId and s.startTime > :now order by s.startTime")
    List<Show> findUpcomingByMovie(@Param("movieId") Long movieId, @Param("now") Instant now);

    @Query("select s from Show s join fetch s.movie join fetch s.screen sc join fetch sc.theatre t "
            + "where s.movie.id = :movieId and t.city = :city and s.startTime > :now order by s.startTime")
    List<Show> findUpcomingByMovieAndCity(@Param("movieId") Long movieId,
                                          @Param("city") String city,
                                          @Param("now") Instant now);

    @Query("select s from Show s join fetch s.movie join fetch s.screen sc join fetch sc.theatre "
            + "where s.id = :id")
    Optional<Show> findByIdWithDetails(@Param("id") Long id);

    /** Every show starting in [from, until), with details, for the admin list. */
    @Query("select s from Show s join fetch s.movie join fetch s.screen sc join fetch sc.theatre "
            + "where s.startTime >= :from and s.startTime < :until order by s.startTime")
    List<Show> findAllBetween(@Param("from") Instant from, @Param("until") Instant until);

    /** How many shows on this screen overlap the time window [start, end)? Must be 0 to schedule. */
    @Query("select count(s) from Show s "
            + "where s.screen.id = :screenId and s.startTime < :end and s.endTime > :start")
    long countOverlapping(@Param("screenId") Long screenId,
                          @Param("start") Instant start,
                          @Param("end") Instant end);
}
