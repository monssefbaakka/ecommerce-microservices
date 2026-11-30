package com.monssef.orderservice.product;

import java.util.List;
import java.util.UUID;

// Body of a reservation in product-service: the lines of the order, handled all together
public record StockRequest(UUID reservationId, List<StockLine> items) {
}
