package com.monssef.productservice.stock;

import com.monssef.productservice.messaging.MessagingConfig;
import com.monssef.productservice.support.Contracts;
import com.monssef.productservice.stock.dto.StockLine;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * This side of the contract of the event product-service reads (contracts/events): the payload of the contract
 * fills every field of the record. A field added to the record must be added to the contract first, which then fails
 * the build of the producer until it sends it.
 */
class OrderCancelledContractTest {

    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    void event_shouldBeReadFromTheContract() {
        List<Contracts.Event> contracts = Contracts.readBy("product-service");

        assertThat(contracts).extracting(Contracts.Event::type).containsExactly(MessagingConfig.ORDER_CANCELLED);
        OrderCancelled event = json.treeToValue(contracts.getFirst().payload(), OrderCancelled.class);
        assertThat(event).isEqualTo(new OrderCancelled(7L,
                UUID.fromString("7b0f3f3e-6b7c-4a55-9b5e-0f6f4c0f1a11"), List.of(new StockLine(1L, 2))));
    }
}
