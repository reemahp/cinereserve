package com.cinereserve.ratelimit;

import com.cinereserve.auth.AuthUser;
import com.cinereserve.metrics.BookingMetrics;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Per-client request limits for /api/**, so one script cannot hog the service or guess passwords.
 *
 *   auth   - POST /api/auth/login, /register   (strict: slows down password guessing)
 *   write  - POST/DELETE /api/bookings/**      (holding/paying/cancelling)
 *   api    - everything else under /api
 *
 * The client is the logged-in user id when there is a valid token, otherwise the IP address.
 * Over the limit -> 429 RATE_LIMITED with a Retry-After header (seconds).
 *
 * The buckets live in this JVM's memory: with several app instances each one counts separately.
 * A shared store (Redis) or the API gateway would make the limit global (ARCHITECTURE.md section 9.6).
 */
public class RateLimitFilter extends OncePerRequestFilter {

    private final RateLimitProperties props;
    private final BookingMetrics metrics;
    private final Map<String, TokenBucket> buckets = new ConcurrentHashMap<>();

    public RateLimitFilter(RateLimitProperties props, BookingMetrics metrics) {
        this.props = props;
        this.metrics = metrics;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !props.enabled() || !request.getRequestURI().startsWith("/api/")
                || "OPTIONS".equals(request.getMethod());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String uri = request.getRequestURI();
        String method = request.getMethod();
        String tier;
        int perMinute;
        if ("POST".equals(method) && uri.startsWith("/api/auth/")) {
            tier = "auth";
            perMinute = props.authPerMinute();
        } else if (!"GET".equals(method) && uri.startsWith("/api/bookings")) {
            tier = "write";
            perMinute = props.writePerMinute();
        } else {
            tier = "api";
            perMinute = props.apiPerMinute();
        }

        long now = System.nanoTime();
        TokenBucket bucket = buckets.computeIfAbsent(tier + "|" + clientId(request),
                k -> new TokenBucket(perMinute, TimeUnit.MINUTES.toNanos(1), now));
        long waitNanos = bucket.tryConsume(now);
        if (waitNanos == 0) {
            chain.doFilter(request, response);
            return;
        }

        metrics.rateLimited(tier);
        long retryAfter = Math.max(1, TimeUnit.NANOSECONDS.toSeconds(waitNanos) + 1);
        response.setStatus(429);
        response.setHeader("Retry-After", String.valueOf(retryAfter));
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write("{\"status\":429,\"code\":\"RATE_LIMITED\",\"message\":\"Too many requests. "
                + "Please wait " + retryAfter + " second(s) and try again.\",\"details\":[]}");
    }

    /** Drops buckets nobody used for 10 minutes, so memory does not grow forever. */
    public void evictIdle() {
        long cutoff = System.nanoTime() - TimeUnit.MINUTES.toNanos(10);
        buckets.values().removeIf(b -> b.lastUsed() < cutoff);
    }

    int bucketCount() {
        return buckets.size();
    }

    private static String clientId(HttpServletRequest request) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AuthUser user) {
            return "user:" + user.id();
        }
        // Behind a reverse proxy you would read X-Forwarded-For here, but only from a TRUSTED proxy.
        return "ip:" + request.getRemoteAddr();
    }
}
