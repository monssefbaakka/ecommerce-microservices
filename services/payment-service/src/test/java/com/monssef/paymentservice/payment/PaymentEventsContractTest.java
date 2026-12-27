package com.monssef.paymentservice.payment;

import com.monssef.paymentservice.messaging.Outbox;
import com.monssef.paymentservice.order.OrderStatus;
import com.monssef.paymentservice.order.OrderSummary;
import com.monssef.paymentservice.support.Contracts;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

/**
 * This side of the contracts of the events payment-service publishes (contracts/events): each one is written to the
 * outbox under its type, with at least the fields its readers rely on.
 */
@ExtendWith(MockitoExtension.class)
class PaymentEventsContractTest {

    @Mock
    private Outbox outbox;

    static List<Contracts.Event> contracts() {
        return Contracts.publishedBy("payment-service");
    }

    @ParameterizedTest
    @MethodSource("contracts")
    void event_shouldHaveTheFieldsOfTheContract(Contracts.Event contract) throws Exception {
        PaymentEvents events = new PaymentEvents(outbox);
        Payment payment = new Payment(new OrderSummary(7L, "john@example.com", OrderStatus.PENDING,
                new BigDecimal("1999.98")), "4242424242424242", PaymentStatus.SUCCEEDED);
        payment.setId(3L);
        switch (contract.type()) {
            case "payment.succeeded" -> events.succeeded(payment);
            case "payment.refunded" -> events.refunded(payment, "Order 7 is CANCELLED");
            default -> throw new AssertionError("No test for the contract " + contract);
        }

        ArgumentCaptor<Object> published = ArgumentCaptor.forClass(Object.class);
        verify(outbox).append(eq(contract.type()), published.capture());
        Contracts.assertIncludes(contract.payload().toString(), published.getValue());
    }
}
