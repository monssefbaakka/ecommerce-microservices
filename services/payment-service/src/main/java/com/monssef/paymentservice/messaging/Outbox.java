package com.monssef.paymentservice.messaging;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;

/**
 * Where a change leaves the event that tells the other services about it, in its own transaction: a crash
 * or a broker down between the two can neither lose the event nor publish one about a change rolled back.
 * OutboxPublisher sends it a moment later.
 */
@Component
@RequiredArgsConstructor
public class Outbox {

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;
    private final EventTracing tracing;

    // type: the routing key, e.g. payment.succeeded
    @Transactional(propagation = Propagation.MANDATORY)
    public void append(String type, Object payload) {
        jdbcTemplate.update("INSERT INTO outbox_events (id, type, payload, trace_parent, created_at, next_attempt_at) "
                        + "VALUES (?, ?, ?, ?, now(), now())",
                UUID.randomUUID(), type, objectMapper.writeValueAsString(payload), tracing.current());
    }
}
