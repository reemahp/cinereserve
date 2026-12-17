package com.cinereserve.ratelimit;

/**
 * The classic token bucket: holds up to {@code capacity} tokens and refills {@code capacity} tokens
 * per {@code periodNanos}, smoothly. Each request takes one token; no token = request rejected.
 * Allows short bursts (a full bucket) but caps the long-run rate.
 */
final class TokenBucket {

    private final int capacity;
    private final double tokensPerNano;
    private double tokens;
    private long lastRefill;
    private volatile long lastUsed;

    TokenBucket(int capacity, long periodNanos, long now) {
        this.capacity = capacity;
        this.tokensPerNano = (double) capacity / periodNanos;
        this.tokens = capacity;
        this.lastRefill = now;
        this.lastUsed = now;
    }

    /** @return 0 if a token was taken, otherwise the nanoseconds until one is available. */
    synchronized long tryConsume(long now) {
        tokens = Math.min(capacity, tokens + (now - lastRefill) * tokensPerNano);
        lastRefill = now;
        lastUsed = now;
        if (tokens >= 1) {
            tokens -= 1;
            return 0;
        }
        return (long) Math.ceil((1 - tokens) / tokensPerNano);
    }

    long lastUsed() {
        return lastUsed;
    }
}
