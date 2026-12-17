package com.cinereserve;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cinereserve.booking.BookingRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/** Retrying the same request with the same Idempotency-Key must not hold seats or charge twice. */
@SpringBootTest(properties = {
        "cinereserve.seed.enabled=false",
        "cinereserve.booking.expiry-job-enabled=false",
        "cinereserve.rate-limit.enabled=false"})
@AutoConfigureMockMvc
@Import(TestShows.class)
class IdempotencyApiTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired TestShows testShows;
    @Autowired BookingRepository bookingRepository;

    TestShows.Fixture f;
    String token;

    @BeforeEach
    void setUp() throws Exception {
        f = testShows.create(0);
        String email = "idem-" + System.nanoTime() + "@test.com";
        String body = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Idem\",\"email\":\"" + email + "\",\"password\":\"secret123\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        token = json.readTree(body).get("token").asText();
    }

    @Test
    void sameKeyTwice_returnsTheFirstAnswer_andHoldsOnlyOnce() throws Exception {
        String request = holdBody(f.showSeatIds().get(0));

        JsonNode first = json.readTree(mvc.perform(hold("key-1", request))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString());

        mvc.perform(hold("key-1", request))
                .andExpect(status().isCreated())
                .andExpect(header().string("Idempotent-Replayed", "true"))
                .andExpect(jsonPath("$.id").value(first.get("id").asLong()))
                .andExpect(jsonPath("$.reference").value(first.get("reference").asText()));

        assertThat(bookingRepository.countByShowId(f.showId())).isEqualTo(1);
    }

    @Test
    void withoutKey_aRetryIsJustANewRequest() throws Exception {
        String request = holdBody(f.showSeatIds().get(0));
        mvc.perform(hold(null, request)).andExpect(status().isCreated());
        mvc.perform(hold(null, request)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SEAT_UNAVAILABLE"));
    }

    @Test
    void sameKeyForADifferentRequest_isRejected() throws Exception {
        mvc.perform(hold("key-2", holdBody(f.showSeatIds().get(0)))).andExpect(status().isCreated());
        mvc.perform(hold("key-2", holdBody(f.showSeatIds().get(1))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
    }

    @Test
    void failedRequest_freesTheKeyForARetry() throws Exception {
        Long seat = f.showSeatIds().get(0);
        mvc.perform(hold(null, holdBody(seat))).andExpect(status().isCreated()); // someone else... (same user, no key)
        mvc.perform(hold("key-3", holdBody(seat))).andExpect(status().isConflict());
        // the key was not "used up" by the failure: a later attempt runs again (and fails again, honestly)
        mvc.perform(hold("key-3", holdBody(seat))).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SEAT_UNAVAILABLE"));
    }

    @Test
    void payTwiceWithSameKey_chargesOnce() throws Exception {
        JsonNode held = json.readTree(mvc.perform(hold("key-4", holdBody(f.showSeatIds().get(0))))
                .andReturn().getResponse().getContentAsString());
        String card = "{\"cardHolder\":\"T\",\"cardNumber\":\"4242424242424242\",\"expiry\":\"12/40\",\"cvv\":\"123\"}";
        String url = "/api/bookings/" + held.get("id").asLong() + "/pay";

        String firstPayment = json.readTree(mvc.perform(post(url).header("Authorization", "Bearer " + token)
                        .header("Idempotency-Key", "pay-1").contentType(MediaType.APPLICATION_JSON).content(card))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString())
                .get("paymentReference").asText();

        // Without the key the second attempt would be "409 ALREADY_PAID"; with it, the client gets its receipt again.
        mvc.perform(post(url).header("Authorization", "Bearer " + token)
                        .header("Idempotency-Key", "pay-1").contentType(MediaType.APPLICATION_JSON).content(card))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentReference").value(firstPayment));
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder hold(String key, String body) {
        var builder = post("/api/bookings").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(body);
        return key == null ? builder : builder.header("Idempotency-Key", key);
    }

    private String holdBody(Long seat) {
        return "{\"showId\":" + f.showId() + ",\"showSeatIds\":[" + seat + "]}";
    }
}
