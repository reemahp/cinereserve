package com.cinereserve.catalog;

import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MovieRepository extends JpaRepository<Movie, Long> {

    /** Movies that have at least one show in the future. */
    @Query("select m from Movie m "
            + "where exists (select 1 from Show s where s.movie = m and s.startTime > :now) "
            + "order by m.title")
    List<Movie> findNowShowing(@Param("now") Instant now);

    /** Same, but only shows in theatres of one city. */
    @Query("select m from Movie m "
            + "where exists (select 1 from Show s join s.screen sc join sc.theatre t "
            + "              where s.movie = m and s.startTime > :now and t.city = :city) "
            + "order by m.title")
    List<Movie> findNowShowingInCity(@Param("now") Instant now, @Param("city") String city);
}
