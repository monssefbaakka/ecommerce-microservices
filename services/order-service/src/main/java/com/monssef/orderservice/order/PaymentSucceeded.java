package com.monssef.orderservice.order;

import java.math.BigDecimal;

// Event payment.succeeded of payment-service: the card was charged for the order
public record PaymentSucceeded(Long paymentId, Long orderId, BigDecimal amount) {
}
