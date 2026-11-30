package com.monssef.paymentservice.payment;

import com.monssef.paymentservice.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

// The simulated card network and its memory
class CardProcessorIT extends IntegrationTest {

    private static final BigDecimal TOTAL = new BigDecimal("1999.98");

    @Autowired
    private CardProcessor processor;

    @Test
    void charge_shouldDeclineOnlyACardEndingWith0002() {
        assertThat(processor.charge(1L, CARD, TOTAL)).isEqualTo(ChargeStatus.ACCEPTED);
        assertThat(processor.charge(2L, DECLINED_CARD, TOTAL)).isEqualTo(ChargeStatus.DECLINED);
        assertThat(processor.charge(3L, "0002424242424242", TOTAL)).isEqualTo(ChargeStatus.ACCEPTED);
    }

    @Test
    void charge_shouldBeMadeOnce_whenAskedAgain() {
        processor.charge(1L, CARD, TOTAL);

        assertThat(processor.charge(1L, CARD, TOTAL)).isEqualTo(ChargeStatus.ACCEPTED);
        assertThat(charges()).containsExactly("ACCEPTED");
    }

    @Test
    void findOrVoid_shouldGiveTheOutcomeOfTheCharge() {
        processor.charge(1L, DECLINED_CARD, TOTAL);

        assertThat(processor.findOrVoid(1L)).isEqualTo(ChargeStatus.DECLINED);
    }

    @Test
    void findOrVoid_shouldRefuseAChargeThatArrivesLater() {
        assertThat(processor.findOrVoid(1L)).isEqualTo(ChargeStatus.VOIDED);

        assertThat(processor.charge(1L, CARD, TOTAL)).isEqualTo(ChargeStatus.VOIDED);
    }

    @Test
    void refund_shouldOnlyTouchAnAcceptedCharge() {
        processor.charge(1L, CARD, TOTAL);
        processor.charge(2L, DECLINED_CARD, TOTAL);

        processor.refund(1L);
        processor.refund(1L);
        processor.refund(2L);

        assertThat(charges()).containsExactly("REFUNDED", "DECLINED");
    }

    @Test
    void shouldNeverStoreTheCardNumber() {
        processor.charge(1L, CARD, TOTAL);

        assertThat(jdbcTemplate.queryForList("SELECT * FROM card_charges").toString()).doesNotContain(CARD);
    }
}
