package com.flashseat.booking.service;

import com.flashseat.booking.dto.ShowSeatResponse;
import com.flashseat.booking.entity.SeatStatus;
import org.junit.jupiter.api.Test;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.*;

class ShowReadCacheTest {
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> values = mock(ValueOperations.class);
    private final JsonMapper mapper = JsonMapper.builder().build();
    private final ShowReadCache cache = new ShowReadCache(redis, mapper, true, new SimpleMeterRegistry());
    private final TypeReference<List<ShowSeatResponse>> type = new TypeReference<>() {
    };
    private final String key = ShowReadCache.seatsKey(1L);
    private final List<ShowSeatResponse> data = List.of(new ShowSeatResponse(1L, 1L, 1L, "A1", "A", SeatStatus.AVAILABLE, new BigDecimal("400.00")));

    @Test
    void hitDeserializesWithoutDatabase() {
        when(redis.opsForValue()).thenReturn(values);
        when(values.get(key)).thenReturn(mapper.writeValueAsString(data));
        var result = cache.read(key, Duration.ofSeconds(10), type, () -> {
            throw new AssertionError("Unexpected database read");
        });
        assertEquals(1L, result.getFirst().getId());
        assertEquals(SeatStatus.AVAILABLE, result.getFirst().getStatus());
        assertEquals(0, data.getFirst().getPrice().compareTo(result.getFirst().getPrice()));
    }

    @Test
    void missClaimsFillAndLoads() {
        when(redis.opsForValue()).thenReturn(values);
        when(values.setIfAbsent(eq(key), startsWith("loading:"), eq(Duration.ofSeconds(5)))).thenReturn(true);
        assertSame(data, cache.read(key, Duration.ofSeconds(10), type, () -> data));
        verify(redis).execute(any(org.springframework.data.redis.core.script.RedisScript.class), eq(List.of(key)), startsWith("loading:"), eq("10000"), eq(mapper.writeValueAsString(data)));
    }

    @Test
    void competingReaderWaitsForFillWithoutDatabase() {
        when(redis.opsForValue()).thenReturn(values);
        when(values.get(key)).thenReturn("loading:other", mapper.writeValueAsString(data));
        var result = cache.read(key, Duration.ofSeconds(10), type, () -> {
            throw new AssertionError("Unexpected database read");
        });
        assertEquals(1L, result.getFirst().getId());
    }

    @Test
    void outageFallsBack() {
        when(redis.opsForValue()).thenThrow(new DataAccessResourceFailureException("offline"));
        assertSame(data, cache.read(key, Duration.ofSeconds(10), type, () -> data));
    }

    @Test
    void disabledSkipsRedis() {
        var disabled = new ShowReadCache(redis, mapper, false, new SimpleMeterRegistry());
        assertSame(data, disabled.read(key, Duration.ofSeconds(10), type, () -> data));
        disabled.invalidateAfterCommit(key);
        verifyNoInteractions(redis);
    }

    @Test
    void invalidatesOnlyAfterCommit() {
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            cache.invalidateAfterCommit(key);
            verifyNoInteractions(redis);
            TransactionSynchronizationManager.getSynchronizations().forEach(s -> s.afterCommit());
            verify(redis).delete(key);
        } finally {
            TransactionSynchronizationManager.clear();
        }
    }
}
