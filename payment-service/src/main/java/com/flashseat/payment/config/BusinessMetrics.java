package com.flashseat.payment.config;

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
        register(registry, "payments", "PENDING");
        register(registry, "payments", "SUCCESS");
        register(registry, "payments", "FAILED");
        register(registry, "refunds", "SUCCESS");
        register(registry, "outbox_events", "PENDING");
        register(registry, "outbox_events", "PROCESSING");
        register(registry, "outbox_events", "PUBLISHED");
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
