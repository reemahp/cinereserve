package com.cinereserve.ratelimit;

import com.cinereserve.metrics.BookingMetrics;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration
@EnableConfigurationProperties(RateLimitProperties.class)
public class RateLimitConfig {

    private RateLimitFilter filter;

    /** Not a servlet-filter bean on its own: SecurityConfig adds it to the security chain (after JWT). */
    @Bean
    public RateLimitFilter rateLimitFilter(RateLimitProperties props, BookingMetrics metrics) {
        filter = new RateLimitFilter(props, metrics);
        return filter;
    }

    @Bean
    public org.springframework.boot.web.servlet.FilterRegistrationBean<RateLimitFilter> rateLimitFilterRegistration(
            RateLimitFilter rateLimitFilter) {
        var registration = new org.springframework.boot.web.servlet.FilterRegistrationBean<>(rateLimitFilter);
        registration.setEnabled(false); // only run inside the security chain, not a second time
        return registration;
    }

    @Scheduled(fixedDelayString = "PT5M")
    public void evictIdleBuckets() {
        if (filter != null) {
            filter.evictIdle();
        }
    }
}
