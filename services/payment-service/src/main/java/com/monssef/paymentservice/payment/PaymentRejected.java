package com.monssef.paymentservice.payment;

// Event order.payment-rejected of order-service: the card was charged for an order that cannot be paid any more
public record PaymentRejected(Long orderId, Long paymentId, String reason) {
}
