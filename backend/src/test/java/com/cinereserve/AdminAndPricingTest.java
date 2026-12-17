package com.cinereserve;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Admin API end to end over HTTP: theatre -> screen with tiers -> movie -> show with tier prices,
 * then a customer holds one seat of each tier and pays the sum of the tier prices.
 * Uses the seeded admin and demo accounts.
 */
@SpringBootTest(properties = {"cinereserve.rate-limit.enabled=false", "cinereserve.booking.expiry-job-enabled=false"})
@AutoConfigureMockMvc
class AdminAndPricingTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    String admin;
    String user;

    @BeforeEach
    void login() throws Exception {
        admin = token("admin@cinereserve.com", "admin123");
        user = token("demo@cinereserve.com", "demo123");
    }

    @Test
    void adminBuildsATheatre_andTierPricesAreCharged() throws Exception {
        long theatreId = id(call(admin, post("/api/admin/theatres"),
                "{\"name\":\"Tier Test\",\"city\":\"Testpur\",\"address\":\"1 Road\"}", 201));
        // 4 rows: A,B standard, C premium, D recliner
        long screenId = id(call(admin, post("/api/admin/theatres/" + theatreId + "/screens"),
                "{\"name\":\"Hall\",\"rows\":4,\"seatsPerRow\":3,\"premiumRows\":1,\"reclinerRows\":1}", 201));
        long movieId = id(call(admin, post("/api/admin/movies"),
                "{\"title\":\"Tiered\",\"durationMinutes\":90,\"language\":\"English\",\"genre\":\"Drama\",\"rating\":7}", 201));
        String start = Instant.now().plus(2, ChronoUnit.DAYS).truncatedTo(ChronoUnit.HOURS).toString();
        JsonNode show = call(admin, post("/api/admin/shows"), "{\"movieId\":" + movieId + ",\"screenId\":" + screenId
                + ",\"startTime\":\"" + start + "\",\"price\":100,\"reclinerPrice\":300}", 201);
        assertThat(show.get("premiumPrice").decimalValue()).isEqualByComparingTo("150"); // default 1.5x
        assertThat(show.get("reclinerPrice").decimalValue()).isEqualByComparingTo("300"); // given

        JsonNode seats = call(user, get("/api/shows/" + id(show) + "/seats"), null, 200).get("seats");
        assertThat(seats.get(0).get("tier").asText()).isEqualTo("STANDARD");   // A1
        assertThat(seats.get(6).get("tier").asText()).isEqualTo("PREMIUM");    // C1
        assertThat(seats.get(9).get("tier").asText()).isEqualTo("RECLINER");   // D1
        assertThat(seats.get(9).get("price").decimalValue()).isEqualByComparingTo("300");

        JsonNode booking = call(user, post("/api/bookings"), "{\"showId\":" + id(show) + ",\"showSeatIds\":["
                + id(seats.get(0)) + "," + id(seats.get(6)) + "," + id(seats.get(9)) + "]}", 201);
        assertThat(booking.get("totalAmount").decimalValue()).isEqualByComparingTo("550"); // 100 + 150 + 300

        // A show with a booking cannot be deleted; the admin list shows it.
        mvc.perform(delete("/api/admin/shows/" + id(show)).header("Authorization", "Bearer " + admin))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SHOW_HAS_BOOKINGS"));
        JsonNode list = call(admin, get("/api/admin/shows?days=7"), null, 200);
        assertThat(list.findValues("id").stream().map(JsonNode::asLong)).contains(id(show));
    }

    @Test
    void unbookedShowCanBeDeleted_andOverlapsAreRefused() throws Exception {
        JsonNode theatres = call(user, get("/api/theatres"), null, 200);
        long screenId = theatres.get(0).get("screens").get(0).get("id").asLong();
        long movieId = id(call(admin, post("/api/admin/movies"),
                "{\"title\":\"Short\",\"durationMinutes\":60}", 201));
        String start = Instant.now().plus(30, ChronoUnit.DAYS).truncatedTo(ChronoUnit.HOURS).toString();
        String body = "{\"movieId\":" + movieId + ",\"screenId\":" + screenId + ",\"startTime\":\"" + start + "\",\"price\":120}";

        long showId = id(call(admin, post("/api/admin/shows"), body, 201));
        mvc.perform(post("/api/admin/shows").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SCREEN_BUSY"));

        mvc.perform(delete("/api/admin/shows/" + showId).header("Authorization", "Bearer " + admin))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/shows/" + showId + "/seats")).andExpect(status().isNotFound());
    }

    @Test
    void customersCannotUseTheAdminApi() throws Exception {
        mvc.perform(get("/api/admin/movies").header("Authorization", "Bearer " + user)).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/movies")).andExpect(status().isUnauthorized());
    }

    @Test
    void layoutWithMoreTierRowsThanRows_isRejected() throws Exception {
        long theatreId = id(call(admin, post("/api/admin/theatres"), "{\"name\":\"X\",\"city\":\"Y\"}", 201));
        mvc.perform(post("/api/admin/theatres/" + theatreId + "/screens").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"S\",\"rows\":2,\"seatsPerRow\":2,\"premiumRows\":2,\"reclinerRows\":1}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_LAYOUT"));
    }

    // ---------------------------------------------------------------- helpers

    private JsonNode call(String token, MockHttpServletRequestBuilder req, String body, int expected) throws Exception {
        req.header("Authorization", "Bearer " + token);
        if (body != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        String text = mvc.perform(req).andExpect(status().is(expected)).andReturn().getResponse().getContentAsString();
        return json.readTree(text);
    }

    private static long id(JsonNode node) {
        return node.get("id").asLong();
    }

    private String token(String email, String password) throws Exception {
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("token").asText();
    }
}
