package com.cinereserve;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/** /actuator/prometheus exposes the business counters that the Grafana dashboard charts. */
@SpringBootTest(properties = {"cinereserve.seed.enabled=false", "cinereserve.rate-limit.enabled=false"})
@AutoConfigureMockMvc
@AutoConfigureObservability(tracing = false)
@Import(TestShows.class)
class MetricsEndpointTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired TestShows testShows;

    @Test
    void holdsAndConflictsAreCounted() throws Exception {
        TestShows.Fixture f = testShows.create(0);
        String token = json.readTree(mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"M\",\"email\":\"m" + System.nanoTime() + "@t.com\",\"password\":\"secret123\"}"))
                .andReturn().getResponse().getContentAsString()).get("token").asText();
        String body = "{\"showId\":" + f.showId() + ",\"showSeatIds\":[" + f.showSeatIds().get(0) + "]}";

        mvc.perform(post("/api/bookings").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isCreated());
        mvc.perform(post("/api/bookings").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isConflict());

        String metrics = mvc.perform(get("/actuator/prometheus")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(metrics)
                .contains("cinereserve_bookings_holds_total{application=\"cinereserve\",outcome=\"created\"} 1.0")
                .contains("cinereserve_bookings_holds_total{application=\"cinereserve\",outcome=\"seat_unavailable\"} 1.0")
                .contains("cinereserve_outbox_pending")
                .contains("cinereserve_bookings_hold_duration_seconds_bucket")
                .contains("http_server_requests_seconds_bucket");
    }
}
