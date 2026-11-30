package com.monssef.productservice.stock;

// RELEASED is final: the units went back to the stock, or were never taken (released before it arrived)
public enum ReservationStatus {
    RESERVED,
    RELEASED
}
