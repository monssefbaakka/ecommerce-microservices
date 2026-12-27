package com.monssef.paymentservice.payment;

import com.monssef.paymentservice.messaging.MessagingConfig;
import com.monssef.paymentservice.support.Contracts;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * This side of the contract of the event payment-service reads (contracts/events): the payload of the contract
 * fills every field of the record. A field added to the record must be added to the contract first, which then fails
 * the build of the producer until it sends it.
 */
class PaymentRejectedContractTest {

    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    void event_shouldBeReadFromTheContract() {
        List<Contracts.Event> contracts = Contracts.readBy("payment-service");

        assertThat(contracts).extracting(Contracts.Event::type).containsExactly(MessagingConfig.PAYMENT_REJECTED);
        PaymentRejected event = json.treeToValue(contracts.getFirst().payload(), PaymentRejected.class);
        assertThat(event).isEqualTo(new PaymentRejected(7L, 3L, "Order 7 is CANCELLED"));
    }
}
