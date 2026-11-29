package com.flashseat.booking.config;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
@Profile("observability")
public class BusinessMetrics implements MeterBinder {
    private final JdbcTemplate jdbc;

    public BusinessMetrics(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void bindTo(MeterRegistry registry) {
        register(registry, "bookings", "PENDING");
        register(registry, "bookings", "CONFIRMED");
        register(registry, "bookings", "FAILED");
        register(registry, "bookings", "EXPIRED");
        register(registry, "bookings", "CANCELLED");
        register(registry, "show_seats", "AVAILABLE");
        register(registry, "show_seats", "LOCKED");
        register(registry, "show_seats", "BOOKED");
    }

    private void register(MeterRegistry registry, String table, String status) {
        Gauge.builder("flashseat.db.records", jdbc, db -> {
            try {
                Long count = db.queryForObject("SELECT count(*) FROM " + table + " WHERE status = ?", Long.class, status);
                return count == null ? Double.NaN : count.doubleValue();
            } catch (DataAccessException ex) {
                return Double.NaN;
            }
        }).tag("entity", table).tag("status", status).register(registry);
    }
}
