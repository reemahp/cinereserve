package com.cinereserve.catalog;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ScreenRepository extends JpaRepository<Screen, Long> {

    @Query("select s from Screen s join fetch s.theatre order by s.id")
    List<Screen> findAllWithTheatre();

    /**
     * Locks the screen row (SELECT ... FOR UPDATE). Used when scheduling a show so that two admins
     * cannot schedule overlapping shows on the same screen at the same moment.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Screen s where s.id = :id")
    Optional<Screen> findByIdForUpdate(@Param("id") Long id);
}
