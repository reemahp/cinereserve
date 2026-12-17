package com.cinereserve.ratelimit;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** cinereserve.rate-limit.* in application.yml. */
@ConfigurationProperties(prefix = "cinereserve.rate-limit")
public record RateLimitProperties(boolean enabled, int authPerMinute, int writePerMinute, int apiPerMinute) {

    public RateLimitProperties {
        if (authPerMinute <= 0) {
            authPerMinute = 10;
        }
        if (writePerMinute <= 0) {
            writePerMinute = 30;
        }
        if (apiPerMinute <= 0) {
            apiPerMinute = 300;
        }
    }
}
