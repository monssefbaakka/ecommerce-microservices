package com.monssef.paymentservice.payment;

import com.monssef.paymentservice.messaging.Outbox;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * The events of payment-service, read by order-service (succeeded) and notification-service (refunded).
 * A field is added without breaking a reader, never renamed or removed.
 */
@Component
@RequiredArgsConstructor
public class PaymentEvents {

    public static final String SUCCEEDED = "payment.succeeded";
    public static final String REFUNDED = "payment.refunded";

    private final Outbox outbox;

    public void succeeded(Payment payment) {
        outbox.append(SUCCEEDED, event(payment, null));
    }

    public void refunded(Payment payment, String reason) {
        outbox.append(REFUNDED, event(payment, reason));
    }

    private PaymentEvent event(Payment payment, String reason) {
        return new PaymentEvent(payment.getId(), payment.getOrderId(), payment.getUserEmail(), payment.getAmount(), reason);
    }

    public record PaymentEvent(Long paymentId, Long orderId, String userEmail, BigDecimal amount, String reason) {
    }
}
