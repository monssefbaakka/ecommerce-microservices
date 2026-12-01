package com.monssef.productservice.stock;

import com.monssef.productservice.stock.dto.StockLine;

import java.util.List;
import java.util.UUID;

/**
 * Event order.cancelled of order-service: only the fields used here.
 * reservationId is null for an order placed before the reservations had an id: its lines are given back.
 */
public record OrderCancelled(Long orderId, UUID reservationId, List<StockLine> items) {
}
