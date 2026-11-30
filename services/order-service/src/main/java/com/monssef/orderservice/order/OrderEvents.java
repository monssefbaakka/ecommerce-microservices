package com.monssef.orderservice.order;

import com.monssef.orderservice.messaging.Outbox;
import com.monssef.orderservice.product.StockLine;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * The events of order-service, read by product-service (cancelled), payment-service (payment-rejected)
 * and notification-service. A field is added without breaking a reader, never renamed or removed.
 */
@Component
@RequiredArgsConstructor
public class OrderEvents {

    public static final String PLACED = "order.placed";
    public static final String PAID = "order.paid";
    public static final String CANCELLED = "order.cancelled";
    public static final String PAYMENT_REJECTED = "order.payment-rejected";

    private final Outbox outbox;

    public void placed(Order order) {
        outbox.append(PLACED, new OrderEvent(order.getId(), order.getUserEmail(), order.getTotal(), null));
    }

    public void paid(Order order) {
        outbox.append(PAID, new OrderEvent(order.getId(), order.getUserEmail(), order.getTotal(), order.getPaymentId()));
    }

    public void cancelled(Order order, CancelReason reason) {
        outbox.append(CANCELLED, new OrderCancelled(order.getId(), order.getUserEmail(), order.getTotal(), reason,
                order.getReservationId(),
                order.getItems().stream()
                        .map(item -> new StockLine(item.getProductId(), item.getQuantity()))
                        .toList()));
    }

    // The card was charged for an order that cannot be paid any more: payment-service refunds it
    public void paymentRejected(PaymentSucceeded payment, String reason) {
        outbox.append(PAYMENT_REJECTED, new PaymentRejected(payment.orderId(), payment.paymentId(), reason));
    }

    public record OrderEvent(Long orderId, String userEmail, BigDecimal total, Long paymentId) {
    }

    public record OrderCancelled(Long orderId, String userEmail, BigDecimal total, CancelReason reason,
                                 UUID reservationId, List<StockLine> items) {
    }

    public record PaymentRejected(Long orderId, Long paymentId, String reason) {
    }
}
