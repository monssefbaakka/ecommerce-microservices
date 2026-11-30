package com.monssef.productservice.stock;

import com.monssef.productservice.common.ResourceNotFoundException;
import com.monssef.productservice.product.Product;
import com.monssef.productservice.product.ProductRepository;
import com.monssef.productservice.stock.dto.ReservedItem;
import com.monssef.productservice.stock.dto.StockLine;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The stock of the products, as order-service changes it when an order is placed.
 * All the lines of an order are reserved in one transaction: if one product is unknown (404)
 * or lacks stock (409), no stock changes at all.
 * Each reservation has an id chosen by the caller, so both operations can safely be asked twice.
 */
@Service
@RequiredArgsConstructor
public class StockService {

    private final ProductRepository productRepository;
    private final StockReservationRepository reservationRepository;

    // The rows stay locked until the commit: two orders of the same product run one after the other,
    // and the second one reads the stock left by the first, so the last unit is sold only once.
    // A refusal (404, 409) rolls the reservation back too: nothing is left of it
    @Transactional
    public List<ReservedItem> reserve(UUID reservationId, List<StockLine> lines) {
        boolean first = reservationRepository.insertIfAbsent(reservationId, ReservationStatus.RESERVED.name()) == 1;
        StockReservation reservation = find(reservationId);
        if (reservation.isReleased()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Stock reservation %s was released".formatted(reservationId));
        }
        if (first) {
            take(reservation, sumByProduct(lines));
        }
        return reservation.getItems().stream().map(ReservationItem::toDto).toList();
    }

    // Gives the units back, once. A reservation not received yet is recorded as RELEASED: if it arrives
    // later (a request delayed on the network), it is refused
    @Transactional
    public void release(UUID reservationId) {
        if (reservationRepository.insertIfAbsent(reservationId, ReservationStatus.RELEASED.name()) == 1) {
            return;
        }
        StockReservation reservation = find(reservationId);
        if (reservation.isReleased()) {
            return;
        }
        reservation.setStatus(ReservationStatus.RELEASED); // saved by dirty checking
        giveBack(reservation.getItems().stream()
                .map(item -> new StockLine(item.getProductId(), item.getQuantity()))
                .toList());
    }

    // Also for the orders placed before the reservations had an id. Calling it twice gives the units back
    // twice: the caller makes sure it does not. A product deleted since is skipped
    @Transactional(propagation = Propagation.MANDATORY)
    public void giveBack(List<StockLine> lines) {
        Map<Long, Integer> quantities = sumByProduct(lines);
        Map<Long, Product> products = lockProducts(quantities);
        quantities.forEach((productId, quantity) -> {
            Product product = products.get(productId);
            if (product != null) {
                product.addStock(quantity);
            }
        });
    }

    private void take(StockReservation reservation, Map<Long, Integer> quantities) {
        Map<Long, Product> products = lockProducts(quantities);
        quantities.forEach((productId, quantity) -> {
            Product product = products.get(productId);
            if (product == null) {
                throw new ResourceNotFoundException("Product", productId);
            }
            product.removeStock(quantity); // 409 rolls back the lines already removed; saved by dirty checking
            reservation.getItems().add(new ReservationItem(product, quantity));
        });
    }

    private StockReservation find(UUID id) {
        return reservationRepository.findForUpdateById(id)
                .orElseThrow(() -> new IllegalStateException("Stock reservation %s vanished".formatted(id)));
    }

    // Same product twice in the request: one line with the total, in the order of the request
    private Map<Long, Integer> sumByProduct(List<StockLine> lines) {
        return lines.stream().collect(Collectors.toMap(
                StockLine::getProductId, StockLine::getQuantity, Integer::sum, LinkedHashMap::new));
    }

    private Map<Long, Product> lockProducts(Map<Long, Integer> quantities) {
        return productRepository.findAllForUpdate(quantities.keySet()).stream()
                .collect(Collectors.toMap(Product::getId, Function.identity()));
    }
}
