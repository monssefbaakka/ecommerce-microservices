package com.monssef.productservice.messaging;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Remembers the events already handled. Called in the transaction that applies the event: both are
 * committed or neither, so an event delivered twice is applied once, even by two instances at the same time.
 */
@Component
@RequiredArgsConstructor
public class ProcessedEvents {

    private final JdbcTemplate jdbcTemplate;

    // false: already handled, the caller does nothing
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean isFirstDelivery(UUID eventId) {
        return jdbcTemplate.update("INSERT INTO processed_events (event_id, processed_at) VALUES (?, now()) "
                + "ON CONFLICT (event_id) DO NOTHING", eventId) == 1;
    }
}
