package com.monssef.paymentservice.payment;

import com.monssef.paymentservice.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Payments left INITIATED by a crash, written by hand; the job is called by hand
class PaymentRecoveryIT extends IntegrationTest {

    @Autowired
    private PaymentRecovery recovery;

    @Autowired
    private CardProcessor cardProcessor;

    private long orderId;

    @BeforeEach
    void setUp() {
        orderId = createOrder("john@example.com", "1999.98");
    }

    @Test
    void shouldSucceed_whenTheCardWasChargedBeforeTheCrash() {
        long id = initiated("10 minutes");
        cardProcessor.charge(id, CARD, new BigDecimal("1999.98"));

        recovery.settleAbandoned();
        recovery.settleAbandoned();

        assertThat(paymentStatus(id)).isEqualTo("SUCCEEDED");
        assertThat(outboxTypes()).containsExactly("payment.succeeded"); // the order will be paid
    }

    @Test
    void shouldDecline_whenTheCardWasDeclinedBeforeTheCrash() {
        long id = initiated("10 minutes");
        cardProcessor.charge(id, DECLINED_CARD, new BigDecimal("1999.98"));

        recovery.settleAbandoned();

        assertThat(paymentStatus(id)).isEqualTo("DECLINED");
        assertThat(outboxTypes()).isEmpty();
    }

    @Test
    void shouldFailAndAllowAnotherPayment_whenTheCardWasNeverCharged() throws Exception {
        long id = initiated("10 minutes");
        mockMvc.perform(pay(userToken("john@example.com"), orderId, CARD))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Order %d has a payment in progress".formatted(orderId)));

        recovery.settleAbandoned();

        assertThat(paymentStatus(id)).isEqualTo("FAILED");
        mockMvc.perform(pay(userToken("john@example.com"), orderId, CARD))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("SUCCEEDED"));
    }

    @Test
    void shouldLeaveARecentPaymentAlone() {
        long id = initiated("10 seconds");

        recovery.settleAbandoned();

        assertThat(paymentStatus(id)).isEqualTo("INITIATED");
        assertThat(charges()).isEmpty();
    }

    private long initiated(String age) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO payments (amount, card_last4, created_at, order_id, status, user_email)
                VALUES (1999.98, '4242', now() - ?::interval, ?, 'INITIATED', 'john@example.com') RETURNING id
                """, Long.class, age, orderId);
    }
}
