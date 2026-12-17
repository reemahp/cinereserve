package com.cinereserve.events;

import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface OutboxRepository extends JpaRepository<OutboxEvent, Long> {

    /** Oldest unsent messages first, so the relay keeps the original order. */
    @Query("select o from OutboxEvent o where o.publishedAt is null order by o.id")
    List<OutboxEvent> findUnpublished(Pageable page);

    long countByPublishedAtIsNull();
}
