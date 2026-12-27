package com.monssef.orderservice.order;

import com.monssef.orderservice.messaging.Outbox;
import com.monssef.orderservice.product.ReservedItem;
import com.monssef.orderservice.support.Contracts;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

/**
 * This side of the contracts of the events order-service publishes (contracts/events): each one is written to the
 * outbox under its type, with at least the fields its readers rely on.
 */
@ExtendWith(MockitoExtension.class)
class OrderEventsContractTest {

    @Mock
    private Outbox outbox;

    static List<Contracts.Event> contracts() {
        return Contracts.publishedBy("order-service");
    }

    @ParameterizedTest
    @MethodSource("contracts")
    void event_shouldHaveTheFieldsOfTheContract(Contracts.Event contract) throws Exception {
        OrderEvents events = new OrderEvents(outbox);
        Order order = new Order("john@example.com");
        order.setId(7L);
        order.setReservationId(UUID.fromString("7b0f3f3e-6b7c-4a55-9b5e-0f6f4c0f1a11"));
        order.addItem(new ReservedItem(1L, "iPhone 15", new BigDecimal("999.99"), 2));
        switch (contract.type()) {
            case "order.placed" -> events.placed(order);
            case "order.paid" -> events.paid(order);
            case "order.cancelled" -> events.cancelled(order, CancelReason.EXPIRED);
            case "order.payment-rejected" -> events.paymentRejected(
                    new PaymentSucceeded(3L, 7L, new BigDecimal("1999.98")), "Order 7 is CANCELLED");
            default -> throw new AssertionError("No test for the contract " + contract);
        }

        ArgumentCaptor<Object> published = ArgumentCaptor.forClass(Object.class);
        verify(outbox).append(eq(contract.type()), published.capture());
        Contracts.assertIncludes(contract.payload().toString(), published.getValue());
    }
}
