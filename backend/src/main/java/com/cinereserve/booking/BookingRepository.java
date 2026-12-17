package com.cinereserve.booking;

import java.util.List;
import java.util.Optional;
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
}
