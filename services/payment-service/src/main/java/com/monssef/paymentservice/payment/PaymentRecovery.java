package com.monssef.paymentservice.payment;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;

/**
 * Settles the payments left INITIATED by a crash between the charge and its recording: the card network says
 * whether the card was charged. Safe on several instances: a payment is settled once, under its row lock.
 */
@Slf4j
@Component
public class PaymentRecovery {

    private final PaymentService paymentService;
    private final CardProcessor cardProcessor;
    private final Clock clock;
    private final Duration timeout;

    public PaymentRecovery(PaymentService paymentService, CardProcessor cardProcessor, Clock clock,
                           @Value("${payments.recovery.timeout}") Duration timeout) {
        this.paymentService = paymentService;
        this.cardProcessor = cardProcessor;
        this.clock = clock;
        this.timeout = timeout;
    }

    @Scheduled(initialDelayString = "${payments.recovery.check-interval}",
            fixedDelayString = "${payments.recovery.check-interval}")
    public void settleAbandoned() {
        for (Long id : paymentService.findInitiatedBefore(clock.instant().minus(timeout))) {
            try {
                ChargeStatus charge = cardProcessor.findOrVoid(id);
                log.warn("Payment {} was left INITIATED, its charge is {}", id, charge);
                paymentService.settle(id, charge);
            } catch (RuntimeException e) {
                log.warn("Payment {} not settled, tried again on the next run", id, e);
            }
        }
    }
}
