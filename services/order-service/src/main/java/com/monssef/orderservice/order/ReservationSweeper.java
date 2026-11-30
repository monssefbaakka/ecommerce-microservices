package com.monssef.orderservice.order;

import com.monssef.orderservice.client.ServiceUnavailableException;
import com.monssef.orderservice.product.ProductClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.util.UUID;

/**
 * Releases the reservations whose order was never saved: a crash in between, an answer of product-service that
 * was lost, or product-service down when the units had to go back. Safe to repeat: product-service releases a
 * reservation once, and refuses one that arrives after its release.
 */
@Slf4j
@Component
public class ReservationSweeper {

    private static final int BATCH_SIZE = 100;

    private final PendingReservations pendingReservations;
    private final ProductClient productClient;
    private final TransactionTemplate transactions;
    private final Clock clock;
    private final Duration timeout;

    public ReservationSweeper(PendingReservations pendingReservations, ProductClient productClient,
                              TransactionTemplate transactions, Clock clock,
                              @Value("${orders.reservation-sweep.timeout}") Duration timeout) {
        this.pendingReservations = pendingReservations;
        this.productClient = productClient;
        this.transactions = transactions;
        this.clock = clock;
        this.timeout = timeout;
    }

    @Scheduled(initialDelayString = "${orders.reservation-sweep.check-interval}",
            fixedDelayString = "${orders.reservation-sweep.check-interval}")
    public void releaseAbandoned() {
        for (UUID id : pendingReservations.findOpenedBefore(clock.instant().minus(timeout), BATCH_SIZE)) {
            try {
                transactions.executeWithoutResult(status -> release(id));
            } catch (ServiceUnavailableException e) {
                log.warn("Product service unavailable: abandoned reservations released on the next run");
                return;
            } catch (RuntimeException e) {
                log.warn("Reservation {} not released, tried again on the next run", id, e);
            }
        }
    }

    // Under the row lock: an order being saved right now waits, finds its row gone, and is not saved
    private void release(UUID id) {
        if (pendingReservations.lock(id)) {
            productClient.release(id);
            pendingReservations.close(id);
            log.info("Reservation {} released: its order was never saved", id);
        }
    }
}
