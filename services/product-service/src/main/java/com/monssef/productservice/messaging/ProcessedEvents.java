package com.monssef.productservice.messaging;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Remembers the events already handled. Called in the transaction that applies the event: both are
 * committed or neither, so an event delivered twice is applied once, even by two instances at the same time.
 */
@Component
public class ProcessedEvents {

    private final JdbcTemplate jdbcTemplate;
    private final Duration retention;

    public ProcessedEvents(JdbcTemplate jdbcTemplate, @Value("${processed-events.retention}") Duration retention) {
        this.jdbcTemplate = jdbcTemplate;
        this.retention = retention;
    }

    // false: already handled, the caller does nothing
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean isFirstDelivery(UUID eventId) {
        return jdbcTemplate.update("INSERT INTO processed_events (event_id, processed_at) VALUES (?, now()) "
                + "ON CONFLICT (event_id) DO NOTHING", eventId) == 1;
    }

    // Without it the table grows for ever. Run by every instance: deleting twice changes nothing
    @Scheduled(fixedDelay = 1, timeUnit = TimeUnit.HOURS)
    public void deleteOld() {
        jdbcTemplate.update("DELETE FROM processed_events WHERE processed_at < now() - make_interval(secs => ?)",
                (double) retention.toSeconds());
    }
}
