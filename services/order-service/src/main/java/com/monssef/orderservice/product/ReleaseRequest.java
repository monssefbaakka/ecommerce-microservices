package com.monssef.orderservice.product;

import java.util.UUID;

// Body of a release in product-service, which knows what the reservation holds
public record ReleaseRequest(UUID reservationId) {
}
