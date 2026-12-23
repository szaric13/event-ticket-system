package com.example.event_inventory_service.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.function.IntSupplier;

/**
 * Turns away requests that cannot succeed before they reach PostgreSQL.
 *
 * <p>During an on-sale rush most requests are for tickets that no longer exist. Without the gate each of
 * them would queue for a lock on the same event row. The counter is only a hint: {@link ReservationLedger}
 * makes the real decision, so a wrong or missing counter can never oversell. Counters expire after a short
 * TTL and are reloaded from PostgreSQL, which limits how long any drift lasts.
 */
@Component
public class AvailabilityGate {

    public enum Result {
        /** Tickets were taken from the counter and must be given back if the reservation fails. */
        ACQUIRED,
        SOLD_OUT,
        /** Redis is unavailable, so PostgreSQL decides alone. */
        BYPASSED
    }

    private static final Logger log = LoggerFactory.getLogger(AvailabilityGate.class);

    private static final RedisScript<Long> ACQUIRE = RedisScript.of(new ClassPathResource("lua/acquire.lua"), Long.class);
    private static final RedisScript<Long> GIVE_BACK = RedisScript.of(new ClassPathResource("lua/give_back.lua"), Long.class);

    private final StringRedisTemplate redis;
    private final Duration ttl;

    public AvailabilityGate(StringRedisTemplate redis, @Value("${ticketvault.gate.ttl}") Duration ttl) {
        this.redis = redis;
        this.ttl = ttl;
    }

    /** @param availability reads the true availability; called only when the counter is not loaded */
    public Result tryAcquire(Long eventId, int quantity, IntSupplier availability) {
        try {
            Long result = acquire(eventId, quantity);
            if (result == -1) {
                // Not wrapped by a lock: concurrent loaders write the same or a slightly stale value.
                redis.opsForValue().setIfAbsent(key(eventId), String.valueOf(availability.getAsInt()), ttl);
                result = acquire(eventId, quantity);
            }
            if (result == 1) {
                return Result.ACQUIRED;
            }
            return result == 0 ? Result.SOLD_OUT : Result.BYPASSED;
        } catch (DataAccessException e) {
            log.warn("Redis unavailable, falling back to PostgreSQL: {}", e.getMessage());
            return Result.BYPASSED;
        }
    }

    /** Best effort. If it fails, the counter reads too low until its TTL reloads it. */
    public void giveBack(Long eventId, int quantity) {
        try {
            redis.execute(GIVE_BACK, List.of(key(eventId)), String.valueOf(quantity));
        } catch (DataAccessException e) {
            log.warn("Could not return {} tickets of event {} to Redis: {}", quantity, eventId, e.getMessage());
        }
    }

    private Long acquire(Long eventId, int quantity) {
        return redis.execute(ACQUIRE, List.of(key(eventId)), String.valueOf(quantity));
    }

    static String key(Long eventId) {
        return "inventory:event:" + eventId + ":available";
    }
}
