package com.flashseat.booking.service;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;

import java.time.Duration;
import java.util.List;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class SeatAdmissionLockTest {
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> values = mock(ValueOperations.class);
    private final String key = "flashseat:lock:show-seat:3";

    private void acquisition(Boolean result) {
        when(redis.opsForValue()).thenReturn(values);
        when(values.setIfAbsent(eq(key), anyString(), eq(Duration.ofSeconds(10)))).thenReturn(result);
    }

    @Test
    void disabledBypassesRedis() {
        assertEquals("ok", new SeatAdmissionLock(redis, false).execute(3L, () -> "ok"));
        verifyNoInteractions(redis);
    }

    @Test
    void acquiredRunsOperationAndReleasesSameToken() {
        acquisition(true);
        assertEquals("ok", new SeatAdmissionLock(redis, true).execute(3L, () -> "ok"));
        var token = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(values).setIfAbsent(eq(key), token.capture(), eq(Duration.ofSeconds(10)));
        verify(redis).execute(any(RedisScript.class), eq(List.of(key)), eq(token.getValue()));
    }

    @Test
    void contentionRejectsBeforeDatabaseOperation() {
        acquisition(false);
        Supplier<String> operation = mock(Supplier.class);
        assertThrows(IllegalStateException.class, () -> new SeatAdmissionLock(redis, true).execute(3L, operation));
        verifyNoInteractions(operation);
    }

    @Test
    void unavailableRedisFallsBackToDatabase() {
        when(redis.opsForValue()).thenThrow(new RedisConnectionFailureException("offline"));
        assertEquals("ok", new SeatAdmissionLock(redis, true).execute(3L, () -> "ok"));
    }

    @Test
    void databaseFailureStillReleasesLock() {
        acquisition(true);
        assertThrows(IllegalArgumentException.class, () -> new SeatAdmissionLock(redis, true).execute(3L, () -> {
            throw new IllegalArgumentException("database operation failed");
        }));
        verify(redis).execute(any(RedisScript.class), eq(List.of(key)), anyString());
    }

    @Test
    void releaseFailureDoesNotHideCommittedResult() {
        acquisition(true);
        when(redis.execute(any(RedisScript.class), eq(List.of(key)), anyString()))
                .thenThrow(new RedisConnectionFailureException("offline"));
        assertEquals("ok", new SeatAdmissionLock(redis, true).execute(3L, () -> "ok"));
    }
}
