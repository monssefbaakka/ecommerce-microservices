package com.monssef.productservice.stock;

import com.monssef.productservice.product.Product;
import com.monssef.productservice.stock.dto.ReservedItem;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

// Units of one product held by a reservation, with its name and price at that moment
@Embeddable
@Getter
@NoArgsConstructor
public class ReservationItem {

    @Column(nullable = false)
    private Long productId;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal price;

    @Column(nullable = false)
    private int quantity;

    public ReservationItem(Product product, int quantity) {
        this.productId = product.getId();
        this.name = product.getName();
        this.price = product.getPrice();
        this.quantity = quantity;
    }

    public ReservedItem toDto() {
        return new ReservedItem(productId, name, price, quantity);
    }
}
