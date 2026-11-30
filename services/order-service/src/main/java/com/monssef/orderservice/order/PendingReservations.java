package com.monssef.orderservice.order;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.sql.Timestamp;
import java.util.List;
import java.util.UUID;

/**
 * The reservations asked to product-service for an order that is not saved yet. A row is committed before the
 * call and deleted in the transaction that saves the order: one left behind is released by ReservationSweeper.
 */
@Component
@RequiredArgsConstructor
public class PendingReservations {

    private final JdbcTemplate jdbcTemplate;

    // Committed at once, in a transaction of its own
    @Transactional
    public void open(UUID id) {
        jdbcTemplate.update("INSERT INTO pending_reservations (id, created_at) VALUES (?, now())", id);
    }

    // In the transaction that saves the order. false: the sweeper released it meanwhile, the order must not be saved
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean confirm(UUID id) {
        return jdbcTemplate.update("DELETE FROM pending_reservations WHERE id = ?", id) == 1;
    }

    // Nothing is held under this id (never asked, refused or released)
    @Transactional
    public void close(UUID id) {
        jdbcTemplate.update("DELETE FROM pending_reservations WHERE id = ?", id);
    }

    public List<UUID> findOpenedBefore(Instant deadline, int max) {
        return jdbcTemplate.queryForList("SELECT id FROM pending_reservations WHERE created_at < ? "
                + "ORDER BY created_at LIMIT ?", UUID.class, Timestamp.from(deadline), max);
    }

    // Locked until the end of the transaction: false if it is gone, or being handled by another instance
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean lock(UUID id) {
        return !jdbcTemplate.queryForList("SELECT id FROM pending_reservations WHERE id = ? FOR UPDATE SKIP LOCKED",
                UUID.class, id).isEmpty();
    }
}
