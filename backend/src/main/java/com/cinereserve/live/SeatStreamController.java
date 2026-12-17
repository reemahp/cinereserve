package com.cinereserve.live;

import com.cinereserve.catalog.ShowRepository;
import com.cinereserve.common.ApiException;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** Public, like the seat map itself (GET /api/shows/** is permitted in SecurityConfig). */
@RestController
public class SeatStreamController {

    private final SeatUpdateBroadcaster broadcaster;
    private final ShowRepository showRepository;

    public SeatStreamController(SeatUpdateBroadcaster broadcaster, ShowRepository showRepository) {
        this.broadcaster = broadcaster;
        this.showRepository = showRepository;
    }

    @GetMapping(path = "/api/shows/{id}/seats/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@PathVariable Long id) {
        if (!showRepository.existsById(id)) {
            throw ApiException.notFound("Show not found");
        }
        return broadcaster.subscribe(id);
    }
}
