package com.flashseat.booking.service;

import com.flashseat.booking.repository.ShowRepository;
import com.flashseat.booking.repository.ShowSeatRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@Service
public class WaitingRoom {
    private static final DefaultRedisScript<Long> RATE = new DefaultRedisScript<>("""
            local n = redis.call('INCR', KEYS[1])
            if n == 1 then redis.call('PEXPIRE', KEYS[1], 1000) end
            return n
            """, Long.class);
    // Queue order uses a monotonic sequence, not client timestamps.
    private static final DefaultRedisScript<Long> QUEUE = new DefaultRedisScript<>("""
            local t = redis.call('TIME')
            local now = tonumber(t[1])*1000 + math.floor(tonumber(t[2])/1000)
            local user = ARGV[1]
            local token = ARGV[2]
            for _, k in ipairs({2,3}) do
                local expired = redis.call('ZRANGEBYSCORE', KEYS[k], '-inf', now)
                for _, u in ipairs(expired) do
                    redis.call('ZREM', KEYS[k], u)
                    redis.call('ZREM', KEYS[1], u)
                    redis.call('HDEL', KEYS[4], u)
                end
            end
            local existing = redis.call('HGET', KEYS[4], user)
            if existing and existing ~= token then return -2 end
            if ARGV[3] == 'check' then
                if existing and redis.call('ZSCORE', KEYS[3], user) then return 0 end
                return -3
            end
            if redis.call('ZSCORE', KEYS[3], user) then return 0 end
            if not existing then
                if redis.call('ZCARD', KEYS[1]) >= tonumber(ARGV[5]) then return -1 end
                local seq = redis.call('INCR', KEYS[5])
                redis.call('ZADD', KEYS[1], seq, user)
                redis.call('HSET', KEYS[4], user, token)
            end
            redis.call('ZADD', KEYS[2], now + 600000, user)
            local slots = tonumber(ARGV[4]) - redis.call('ZCARD', KEYS[3])
            if slots > 0 then
                local head = redis.call('ZRANGE', KEYS[1], 0, slots-1)
                for _, u in ipairs(head) do
                    redis.call('ZREM', KEYS[1], u)
                    redis.call('ZREM', KEYS[2], u)
                    redis.call('ZADD', KEYS[3], now + 120000, u)
                end
            end
            for _, k in ipairs(KEYS) do redis.call('EXPIRE', k, 3600) end
            if redis.call('ZSCORE', KEYS[3], user) then return 0 end
            return redis.call('ZRANK', KEYS[1], user) + 1
            """, Long.class);
    private final StringRedisTemplate redis;
    private final ShowRepository shows;
    private final ShowSeatRepository seats;
    private final boolean enabled;
    private final int capacity, maxQueue, rate;

    public WaitingRoom(StringRedisTemplate redis, ShowRepository shows, ShowSeatRepository seats,
                       @Value("${booking.waiting-room.enabled:false}") boolean enabled,
                       @Value("${booking.waiting-room.capacity:20}") int capacity,
                       @Value("${booking.waiting-room.max-queue:10000}") int maxQueue,
                       @Value("${booking.waiting-room.rate:100}") int rate) {
        if (capacity < 1 || maxQueue < 1 || rate < 1) throw new IllegalArgumentException("Invalid waiting room limits");
        this.redis = redis;
        this.shows = shows;
        this.seats = seats;
        this.enabled = enabled;
        this.capacity = capacity;
        this.maxQueue = maxQueue;
        this.rate = rate;
    }

    public record Admission(String status, long position) {
    }

    public Admission join(long showId, long userId, UUID token) {
        if (!enabled) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Waiting room disabled");
        limit("join");
        if (!shows.existsById(showId)) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Show not found");
        long result = run(showId, userId, token, "join");
        io.micrometer.core.instrument.Metrics.counter("flashseat.waiting.poll", "outcome", result == 0 ? "admitted" : "waiting").increment();
        return new Admission(result == 0 ? "ADMITTED" : "WAITING", result);
    }

    public void authorize(long seatId, long userId, UUID token) {
        if (!enabled) return;
        limit("booking");
        if (token == null) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Admission token required");
        long showId = seats.findShowId(seatId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Seat not found"));
        run(showId, userId, token, "check");
    }

    private void limit(String operation) {
        try {
            Long n = redis.execute(RATE, List.of("flashseat:rate:" + operation));
            if (n == null) throw unavailable();
            if (n > rate) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Retry shortly");
        } catch (DataAccessException ex) {
            throw unavailable();
        }
    }

    private long run(long showId, long userId, UUID token, String mode) {
        String prefix = "flashseat:waiting:{" + showId + "}:";
        try {
            Long n = redis.execute(QUEUE, List.of(prefix + "queue", prefix + "waiting-expiry", prefix + "active", prefix + "tokens", prefix + "sequence"),
                    Long.toString(userId), token.toString(), mode, Integer.toString(capacity), Integer.toString(maxQueue));
            if (n == null) throw unavailable();
            if (n == -1) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Queue full");
            if (n < 0) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Invalid or expired admission token");
            return n;
        } catch (DataAccessException ex) {
            throw unavailable();
        }
    }

    private ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Admission temporarily unavailable");
    }
}
