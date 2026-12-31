package com.monssef.productservice.messaging;

import com.monssef.productservice.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

// The ids of the events already handled: forgotten after 30 days, not before
class ProcessedEventsIT extends IntegrationTest {

    @Autowired
    private ProcessedEvents processedEvents;

    @Autowired
    private TransactionTemplate transactions;

    @Test
    void deleteOld_shouldOnlyForgetTheEventsPastTheRetention() {
        UUID old = handled("31 days");
        UUID recent = handled("29 days");

        processedEvents.deleteOld();

        assertThat(jdbcTemplate.queryForList("SELECT event_id FROM processed_events", UUID.class))
                .containsExactly(recent).doesNotContain(old);
        assertThat(isFirstDelivery(recent)).isFalse(); // delivered again: still recognised
    }

    private UUID handled(String age) {
        UUID eventId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO processed_events (event_id, processed_at) VALUES (?, now() - ?::interval)",
                eventId, age);
        return eventId;
    }

    private boolean isFirstDelivery(UUID eventId) {
        return Boolean.TRUE.equals(transactions.execute(status -> processedEvents.isFirstDelivery(eventId)));
    }
}
