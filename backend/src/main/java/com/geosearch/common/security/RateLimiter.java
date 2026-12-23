package com.geosearch.common.security;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Duration;
import java.util.function.LongSupplier;

/**
 * A token bucket per client, in RAM. A client can send a minute's worth of requests at once and then gets new ones at a
 * steady rate.
 */
final class RateLimiter {

    private static final double NANOS_PER_MINUTE = Duration.ofMinutes(1).toNanos();
    private static final int MAX_CLIENTS = 100_000;

    private final int perMinute;
    private final LongSupplier nanoTime;
    /** A bucket that was not used for a minute is full again, so it can be forgotten. */
    private final Cache<String, Bucket> buckets = Caffeine.newBuilder()
            .maximumSize(MAX_CLIENTS)
            .expireAfterAccess(Duration.ofMinutes(2))
            .build();

    /** @param retryAfterSeconds how long to wait before the next request, 0 when this one is allowed */
    record Decision(boolean allowed, int remaining, long retryAfterSeconds) {
    }

    private static final class Bucket {

        private double tokens;
        private long filledAt;

        private Bucket(double tokens, long filledAt) {
            this.tokens = tokens;
            this.filledAt = filledAt;
        }
    }

    /** @param perMinute requests each client can send per minute, more than 0 */
    RateLimiter(int perMinute, LongSupplier nanoTime) {
        this.perMinute = perMinute;
        this.nanoTime = nanoTime;
    }

    int perMinute() {
        return perMinute;
    }

    Decision acquire(String client) {
        long now = nanoTime.getAsLong();
        Bucket bucket = buckets.get(client, key -> new Bucket(perMinute, now));
        synchronized (bucket) {
            double refill = Math.max(0, now - bucket.filledAt) / NANOS_PER_MINUTE * perMinute;
            bucket.tokens = Math.min(perMinute, bucket.tokens + refill);
            bucket.filledAt = Math.max(bucket.filledAt, now);
            if (bucket.tokens < 1) {
                long wait = (long) Math.ceil((1 - bucket.tokens) * 60 / perMinute);
                return new Decision(false, 0, wait);
            }
            bucket.tokens--;
            return new Decision(true, (int) bucket.tokens, 0);
        }
    }
}
