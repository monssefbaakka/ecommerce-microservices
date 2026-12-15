package com.monssef.orderservice.order;

import com.monssef.orderservice.cart.Cart;
import com.monssef.orderservice.cart.CartRepository;
import com.monssef.orderservice.client.ServiceUnavailableException;
import com.monssef.orderservice.common.BusinessMetrics;
import com.monssef.orderservice.order.dto.OrderDTO;
import com.monssef.orderservice.product.ProductClient;
import com.monssef.orderservice.product.ProductInfo;
import com.monssef.orderservice.product.ReservedItem;
import com.monssef.orderservice.product.StockLine;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Turns the cart into an order, whose units are held in another database (product-service). The reservation is
 * recorded here before it is asked: whatever happens next, either the order is saved or the units go back.
 * <p>
 * No transaction is open during a call to product-service: a slow answer would hold a database connection for each
 * order being placed, until none is left for the rest of the service. The cart is read first, its units reserved,
 * then the order is saved in a short transaction, which checks under a lock that the cart is still the one reserved.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrderPlacement {

    private final OrderRepository orderRepository;
    private final CartRepository cartRepository;
    private final ProductClient productClient;
    private final PendingReservations pendingReservations;
    private final OrderEvents events;
    private final OrderMapper mapper;
    private final BusinessMetrics metrics;
    private final TransactionTemplate transactions;

    public OrderDTO placeOrder(String email) {
        List<StockLine> cartLines = cartRepository.findByUserEmail(email)
                .map(OrderPlacement::linesOf)
                .orElseGet(List::of);
        List<StockLine> ordered = withoutDeletedProducts(cartLines);
        if (ordered.isEmpty()) {
            throw emptyCart();
        }
        UUID reservationId = UUID.randomUUID();
        pendingReservations.open(reservationId);
        List<ReservedItem> reserved = reserve(reservationId, ordered);
        OrderDTO placed;
        try {
            placed = transactions.execute(status -> save(email, cartLines, reservationId, reserved));
        } catch (RuntimeException e) {
            giveBack(reservationId);
            throw e;
        }
        metrics.orderPlaced(); // once committed: a refused or failed order is not counted
        return placed;
    }

    // product-service removes the units from the stock (all lines or none: 409 if one lacks stock) and gives the
    // name and price to copy into the order
    private List<ReservedItem> reserve(UUID reservationId, List<StockLine> lines) {
        try {
            return productClient.reserve(reservationId, lines);
        } catch (ServiceUnavailableException e) {
            // The units may have been taken all the same: left to the sweeper. product-service is down or slow,
            // asking it again now would make the user wait for nothing
            throw e;
        } catch (ResponseStatusException e) {
            close(reservationId); // 404 or 409: an answer, nothing was taken
            throw e;
        }
    }

    // The cart stays locked until the commit: of two clicks on "order", the second one finds it empty (400) and gives
    // its units back. Changed since it was read (another tab), it is not what was reserved: 409, nothing is ordered
    private OrderDTO save(String email, List<StockLine> cartLines, UUID reservationId, List<ReservedItem> reserved) {
        Cart cart = cartRepository.findForUpdateByUserEmail(email)
                .filter(locked -> !locked.getItems().isEmpty())
                .orElseThrow(OrderPlacement::emptyCart);
        if (!linesOf(cart).equals(cartLines)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "The cart changed while the order was being placed: check it and order again");
        }
        Order order = new Order(email);
        order.setReservationId(reservationId);
        reserved.forEach(order::addItem);
        Order saved = orderRepository.saveAndFlush(order);
        cart.getItems().clear(); // orphanRemoval deletes the cart lines, those of deleted products too
        events.placed(saved);
        if (!pendingReservations.confirm(reservationId)) {
            throw new ServiceUnavailableException("Product service"); // took too long: released by the sweeper
        }
        return mapper.toDto(saved);
    }

    // Best effort, the original failure is what the user gets: anything left open is swept later
    private void giveBack(UUID reservationId) {
        try {
            productClient.release(reservationId);
            pendingReservations.close(reservationId);
        } catch (RuntimeException e) {
            log.warn("Reservation {} not released now, the sweeper will do it", reservationId, e);
        }
    }

    // Best effort too: releasing a reservation that holds nothing is harmless
    private void close(UUID reservationId) {
        try {
            pendingReservations.close(reservationId);
        } catch (RuntimeException e) {
            log.warn("Reservation {} not closed now, the sweeper will do it", reservationId, e);
        }
    }

    // A product deleted in product-service since it was added is not ordered, as the cart no longer shows it
    private List<StockLine> withoutDeletedProducts(List<StockLine> lines) {
        Map<Long, ProductInfo> products = productClient.findAll(lines.stream().map(StockLine::productId).toList());
        return lines.stream().filter(line -> products.containsKey(line.productId())).toList();
    }

    private static List<StockLine> linesOf(Cart cart) {
        return cart.getItems().stream()
                .map(item -> new StockLine(item.getProductId(), item.getQuantity()))
                .toList();
    }

    private static ResponseStatusException emptyCart() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cart is empty");
    }
}
