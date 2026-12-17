package com.cinereserve;

import static org.assertj.core.api.Assertions.assertThat;

import com.cinereserve.booking.BookingDtos.BookingDto;
import com.cinereserve.booking.BookingDtos.BookingRequest;
import com.cinereserve.booking.BookingService;
import com.cinereserve.live.SeatUpdateBroadcaster;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

/** A real HTTP server + a real SSE client: changes to seats reach an open stream after commit. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "cinereserve.seed.enabled=false",
        "cinereserve.booking.expiry-job-enabled=false",
        "cinereserve.outbox.relay-enabled=false"})
@Import(TestShows.class)
class SeatStreamTest {

    @LocalServerPort int port;
    @Autowired BookingService bookingService;
    @Autowired SeatUpdateBroadcaster broadcaster;
    @Autowired TestShows testShows;

    @Test
    void holdAndCancel_arePushedToSubscribers() throws Exception {
        TestShows.Fixture f = testShows.create(1);
        Long seat = f.showSeatIds().get(0);

        HttpResponse<InputStream> response = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/shows/" + f.showId() + "/seats/stream"))
                        .header("Accept", "text/event-stream").build(),
                HttpResponse.BodyHandlers.ofInputStream());
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Content-Type").orElse("")).startsWith("text/event-stream");

        // Read "data:" lines of the stream on a background thread.
        BlockingQueue<String> events = new LinkedBlockingQueue<>();
        Thread reader = new Thread(() -> {
            try (BufferedReader in = new BufferedReader(new InputStreamReader(response.body(), StandardCharsets.UTF_8))) {
                String event = null;
                for (String line; (line = in.readLine()) != null; ) {
                    if (line.startsWith("event:")) {
                        event = line.substring(6).trim();
                    } else if (line.startsWith("data:")) {
                        events.add(event + " " + line.substring(5).trim());
                    }
                }
            } catch (Exception ignored) {
                // stream closed at the end of the test
            }
        });
        reader.setDaemon(true);
        reader.start();

        assertThat(events.poll(10, TimeUnit.SECONDS)).startsWith("ready ");
        assertThat(broadcaster.subscriberCount()).isEqualTo(1);

        BookingDto held = bookingService.hold(f.userIds().get(0), new BookingRequest(f.showId(), List.of(seat)));
        assertThat(events.poll(10, TimeUnit.SECONDS))
                .isEqualTo("seats [{\"id\":" + seat + ",\"status\":\"HELD\"}]");

        bookingService.cancel(f.userIds().get(0), held.id());
        assertThat(events.poll(10, TimeUnit.SECONDS))
                .isEqualTo("seats [{\"id\":" + seat + ",\"status\":\"AVAILABLE\"}]");

        // A failed attempt (seat taken) changes nothing, so nothing is sent.
        bookingService.hold(f.userIds().get(0), new BookingRequest(f.showId(), List.of(seat)));
        events.poll(10, TimeUnit.SECONDS); // the successful re-hold
        try {
            bookingService.hold(f.userIds().get(0), new BookingRequest(f.showId(), List.of(seat)));
        } catch (RuntimeException expected) {
            // SEAT_UNAVAILABLE
        }
        assertThat(events.poll(1, TimeUnit.SECONDS)).isNull();
        reader.interrupt();
    }

    @Test
    void unknownShow_is404() throws Exception {
        HttpResponse<Void> response = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build().send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/shows/999999/seats/stream")).build(),
                HttpResponse.BodyHandlers.discarding());
        assertThat(response.statusCode()).isEqualTo(404);
    }
}
