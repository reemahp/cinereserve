package com.cinereserve;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/** Login is limited per client; other endpoints have their own, larger budget. */
@SpringBootTest(properties = {
        "cinereserve.seed.enabled=false",
        "cinereserve.rate-limit.auth-per-minute=3",
        "cinereserve.rate-limit.api-per-minute=1000"})
@AutoConfigureMockMvc
class RateLimitApiTest {

    @Autowired MockMvc mvc;

    @Test
    void fourthLoginInAMinute_isRejectedWith429_butBrowsingStillWorks() throws Exception {
        String wrong = "{\"email\":\"nobody@test.com\",\"password\":\"wrong-password\"}";
        for (int i = 0; i < 3; i++) {
            mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(wrong))
                    .andExpect(status().isUnauthorized());
        }
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(wrong))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));

        // A separate bucket: reading the catalogue is not blocked by the failed logins.
        mvc.perform(get("/api/cities")).andExpect(status().isOk());
    }
}
