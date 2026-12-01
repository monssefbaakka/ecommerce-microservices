package com.monssef.productservice.stock.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.UUID;

// The lines of an order, reserved all together. The id makes the request safe to send twice
@Data
@NoArgsConstructor
@AllArgsConstructor
public class StockRequest {

    @NotNull
    private UUID reservationId;

    @NotEmpty
    @Valid
    private List<StockLine> items;
}
