package com.flashseat.booking.service;

import lombok.extern.slf4j.Slf4j;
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

    public ShowReadCache(StringRedisTemplate redis, ObjectMapper mapper,
                         @Value("${booking.cache.enabled:false}") boolean enabled) {
        this.redis = redis;
        this.mapper = mapper;
        this.enabled = enabled;
    }

    public static String showsKey(Long eventId) {
        return "flashseat:cache:shows:" + eventId;
    }

    public static String seatsKey(Long showId) {
        return "flashseat:cache:seats:" + showId;
    }

    public <T> T read(String key, Duration ttl, TypeReference<T> type, Supplier<T> loader) {
        if (!enabled) return loader.get();
        String token = "loading:" + UUID.randomUUID();
        boolean ownsFill = false;
        try {
            String value = redis.opsForValue().get(key);
            if (value != null && !value.startsWith("loading:")) {
                return mapper.readValue(value, type);
            }
            if (value == null) {
                ownsFill = Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key, token, Duration.ofSeconds(5)));
            }
        } catch (RuntimeException ex) {
            log.warn("Cache read unavailable: {}", ex.getClass().getSimpleName());
        }
        // Keep database exceptions outside the cache error handler.
        T result = loader.get();
        if (ownsFill) {
            try {
                redis.execute(FILL, List.of(key), token, Long.toString(ttl.toMillis()), mapper.writeValueAsString(result));
            } catch (RuntimeException ex) {
                log.warn("Cache fill unavailable: {}", ex.getClass().getSimpleName());
            }
        }
        return result;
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
