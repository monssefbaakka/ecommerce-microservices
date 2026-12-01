package com.monssef.paymentservice.payment;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * Simulated card network: no real bank is called and no money moves.
 * Like the test cards of real payment providers, the card number decides the answer:
 * a number ending in 0002 is declined, any other one is accepted.
 * It offers what a real provider does, with the payment id as idempotency key: a charge asked twice is made
 * once, it can be looked up later, given up or refunded. A real one would replace this class without changing
 * PaymentService; its memory (card_charges) is then on its side. Called outside of any transaction.
 */
@Component
@RequiredArgsConstructor
public class CardProcessor {

    static final String DECLINED_SUFFIX = "0002";

    private final JdbcTemplate jdbcTemplate;

    public ChargeStatus charge(Long paymentId, String cardNumber, BigDecimal amount) {
        ChargeStatus answer = cardNumber.endsWith(DECLINED_SUFFIX) ? ChargeStatus.DECLINED : ChargeStatus.ACCEPTED;
        return recordOnce(paymentId, amount, answer);
    }

    // The outcome of a charge asked earlier. Never received: VOIDED, and it will be refused if it arrives late
    public ChargeStatus findOrVoid(Long paymentId) {
        return recordOnce(paymentId, null, ChargeStatus.VOIDED);
    }

    // Asked twice, the money goes back once
    public void refund(Long paymentId) {
        jdbcTemplate.update("UPDATE card_charges SET status = 'REFUNDED' WHERE payment_id = ? AND status = 'ACCEPTED'",
                paymentId);
    }

    // The first answer for a payment is the only one
    private ChargeStatus recordOnce(Long paymentId, BigDecimal amount, ChargeStatus status) {
        jdbcTemplate.update("INSERT INTO card_charges (payment_id, amount, status, created_at) VALUES (?, ?, ?, now()) "
                + "ON CONFLICT (payment_id) DO NOTHING", paymentId, amount, status.name());
        return ChargeStatus.valueOf(jdbcTemplate.queryForObject(
                "SELECT status FROM card_charges WHERE payment_id = ?", String.class, paymentId));
    }
}
