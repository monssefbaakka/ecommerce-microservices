package com.monssef.productservice.stock;

import com.monssef.productservice.stock.dto.ReleaseRequest;
import com.monssef.productservice.stock.dto.ReservedItem;
import com.monssef.productservice.stock.dto.StockRequest;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

// For order-service only (role SERVICE): not routed by the gateway, hidden from Swagger UI
@Hidden
@RestController
@RequestMapping("/internal/stock")
@RequiredArgsConstructor
public class StockController {

    private final StockService stockService;

    // 200 with the name and price of each product, 404 if one is unknown, 409 if one lacks stock or if the
    // reservation was released. Sent again with the same id: the same 200, and the stock changes only once
    @PostMapping("/reservations")
    public List<ReservedItem> reserve(@Valid @RequestBody StockRequest request) {
        return stockService.reserve(request.getReservationId(), request.getItems());
    }

    // 204 whether it was reserved, already released or never received
    @PostMapping("/releases")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void release(@Valid @RequestBody ReleaseRequest request) {
        stockService.release(request.getReservationId());
    }
}
