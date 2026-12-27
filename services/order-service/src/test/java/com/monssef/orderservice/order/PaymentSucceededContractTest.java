package com.monssef.orderservice.order;

import com.monssef.orderservice.messaging.MessagingConfig;
import com.monssef.orderservice.support.Contracts;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * This side of the contract of the event order-service reads (contracts/events): the payload of the contract
 * fills every field of the record. A field added to the record must be added to the contract first, which then fails
 * the build of the producer until it sends it.
 */
class PaymentSucceededContractTest {

    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    void event_shouldBeReadFromTheContract() {
        List<Contracts.Event> contracts = Contracts.readBy("order-service");

        assertThat(contracts).extracting(Contracts.Event::type).containsExactly(MessagingConfig.PAYMENT_SUCCEEDED);
        PaymentSucceeded event = json.treeToValue(contracts.getFirst().payload(), PaymentSucceeded.class);
        assertThat(event).isEqualTo(new PaymentSucceeded(3L, 7L, new BigDecimal("1999.98")));
    }
}
