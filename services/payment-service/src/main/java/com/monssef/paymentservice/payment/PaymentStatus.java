package com.monssef.paymentservice.payment;

// INITIATED is recorded before the card is charged. Then SUCCEEDED (the event payment.succeeded sets the order to
// PAID), DECLINED (the order stays PENDING, the user can try another card) or FAILED (the card was never charged).
// A SUCCEEDED payment becomes REFUNDED when its order was cancelled meanwhile
public enum PaymentStatus {
    INITIATED,
    SUCCEEDED,
    DECLINED,
    FAILED,
    REFUNDED
}
