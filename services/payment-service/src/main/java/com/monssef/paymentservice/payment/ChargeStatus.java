package com.monssef.paymentservice.payment;

// What the card network knows about the charge of a payment
public enum ChargeStatus {
    ACCEPTED,
    DECLINED,
    VOIDED,     // given up before it was asked: never made, and refused from now on
    REFUNDED
}
