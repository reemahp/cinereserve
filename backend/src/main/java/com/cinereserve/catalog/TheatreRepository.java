package com.cinereserve.catalog;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface TheatreRepository extends JpaRepository<Theatre, Long> {

    @Query("select distinct t.city from Theatre t order by t.city")
    List<String> findAllCities();
}
