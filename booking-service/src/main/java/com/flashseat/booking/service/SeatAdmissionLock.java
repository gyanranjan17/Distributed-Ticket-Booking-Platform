package com.flashseat.booking.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

@Service
@Slf4j
public class SeatAdmissionLock {
    private static final Duration TTL = Duration.ofSeconds(10);
    private static final DefaultRedisScript<Long> RELEASE = new DefaultRedisScript<>("""
            if redis.call('GET', KEYS[1]) == ARGV[1] then
                return redis.call('DEL', KEYS[1])
            end
            return 0
            """, Long.class);

    private final StringRedisTemplate redis;
    private final boolean enabled;

    public SeatAdmissionLock(StringRedisTemplate redis,
                             @Value("${booking.redis-lock.enabled:false}") boolean enabled) {
        this.redis = redis;
        this.enabled = enabled;
    }

    public <T> T execute(Long showSeatId, Supplier<T> operation) {
        if (!enabled) return operation.get();
        String key = "flashseat:lock:show-seat:" + showSeatId;
        String token = UUID.randomUUID().toString();
        Boolean acquired;
        try {
            acquired = redis.opsForValue().setIfAbsent(key, token, TTL);
        } catch (DataAccessException ex) {
            io.micrometer.core.instrument.Metrics.counter("flashseat.seat.lock", "outcome", "fallback").increment();
            log.warn("Redis seat lock unavailable; using PostgreSQL guard: {}", ex.getClass().getSimpleName());
            return operation.get();
        }
        if (!Boolean.TRUE.equals(acquired)) {
            io.micrometer.core.instrument.Metrics.counter("flashseat.seat.lock", "outcome", "contended").increment();
            throw new IllegalStateException("Seat reservation is in progress; please retry");
        }
        io.micrometer.core.instrument.Metrics.counter("flashseat.seat.lock", "outcome", "acquired").increment();
        try {
            return operation.get();
        } finally {
            try {
                redis.execute(RELEASE, List.of(key), token);
            } catch (DataAccessException ex) {
                log.warn("Redis seat lock release failed; lease will expire: {}", ex.getClass().getSimpleName());
            }
        }
    }
}
