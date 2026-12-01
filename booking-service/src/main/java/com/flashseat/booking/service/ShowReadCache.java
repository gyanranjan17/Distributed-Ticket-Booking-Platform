package com.flashseat.booking.service;

import lombok.extern.slf4j.Slf4j;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

@Service
@Slf4j
public class ShowReadCache {
    private static final DefaultRedisScript<Long> FILL = new DefaultRedisScript<>("""
            if redis.call('GET', KEYS[1]) == ARGV[1] then
                redis.call('PSETEX', KEYS[1], ARGV[2], ARGV[3])
                return 1
            end
            return 0
            """, Long.class);
    private final StringRedisTemplate redis;
    private final ObjectMapper mapper;
    private final boolean enabled;
    private final MeterRegistry metrics;
    private static final DefaultRedisScript<Long> RELEASE = new DefaultRedisScript<>("""
            if redis.call('GET', KEYS[1]) == ARGV[1] then
                return redis.call('DEL', KEYS[1])
            end
            return 0
            """, Long.class);

    public ShowReadCache(StringRedisTemplate redis, ObjectMapper mapper,
                         @Value("${booking.cache.enabled:false}") boolean enabled, MeterRegistry metrics) {
        this.redis = redis;
        this.mapper = mapper;
        this.enabled = enabled;
        this.metrics = metrics;
    }

    public static String showsKey(Long eventId) {
        return "flashseat:cache:shows:" + eventId;
    }

    public static String seatsKey(Long showId) {
        return "flashseat:cache:seats:" + showId;
    }

    public <T> T read(String key, Duration ttl, TypeReference<T> type, Supplier<T> loader) {
        if (!enabled) {
            count(key, "disabled");
            return load(key, loader);
        }
        String token = "loading:" + UUID.randomUUID();
        boolean ownsFill = false;
        boolean waited = false;
        long deadline = System.nanoTime() + Duration.ofMillis(750).toNanos();
        try {
            while (true) {
                String value = redis.opsForValue().get(key);
                if (value != null && !value.startsWith("loading:")) {
                    T result = mapper.readValue(value, type);
                    count(key, waited ? "coalesced" : "hit");
                    return result;
                }
                if (value == null && Boolean.TRUE.equals(redis.opsForValue()
                        .setIfAbsent(key, token, Duration.ofSeconds(5)))) {
                    ownsFill = true;
                    break;
                }
                if (System.nanoTime() >= deadline) break;
                waited = true;
                Thread.sleep(10);
            }
            count(key, "miss");
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted waiting for cache fill", ex);
        } catch (RuntimeException ex) {
            count(key, "error");
            log.warn("Cache read unavailable: {}", ex.getClass().getSimpleName());
        }
        try {
            T result = load(key, loader);
            if (ownsFill) {
                try {
                    redis.execute(FILL, List.of(key), token, Long.toString(ttl.toMillis()),
                            mapper.writeValueAsString(result));
                } catch (RuntimeException ex) {
                    log.warn("Cache fill unavailable: {}", ex.getClass().getSimpleName());
                }
            }
            return result;
        } finally {
            if (ownsFill) {
                try {
                    redis.execute(RELEASE, List.of(key), token);
                } catch (RuntimeException ex) {
                    log.warn("Cache token release unavailable: {}", ex.getClass().getSimpleName());
                }
            }
        }
    }

    private void count(String key, String outcome) {
        metrics.counter("flashseat.cache.requests", "cache", cacheName(key), "outcome", outcome).increment();
    }

    private <T> T load(String key, Supplier<T> loader) {
        metrics.counter("flashseat.cache.db.loads", "cache", cacheName(key)).increment();
        return loader.get();
    }

    private String cacheName(String key) {
        return key.startsWith("flashseat:cache:seats:") ? "seats" : "shows";
    }

    public void invalidateAfterCommit(String key) {
        if (!enabled) return;
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || !TransactionSynchronizationManager.isSynchronizationActive()) {
            throw new IllegalStateException("Cache invalidation requires an active transaction");
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    redis.delete(key);
                } catch (RuntimeException ex) {
                    log.warn("Cache invalidation unavailable; TTL will expire: {}", ex.getClass().getSimpleName());
                }
            }
        });
    }
}
