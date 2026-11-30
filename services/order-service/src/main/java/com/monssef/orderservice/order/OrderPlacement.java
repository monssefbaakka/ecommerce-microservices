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
        Attempt attempt = new Attempt(UUID.randomUUID());
        pendingReservations.open(attempt.reservationId);
        OrderDTO placed;
        try {
            placed = transactions.execute(status -> place(email, attempt));
        } catch (RuntimeException e) {
            undo(attempt);
            throw e;
        }
        metrics.orderPlaced(); // once committed: a refused or failed order is not counted
        return placed;
    }

    // product-service removes the units from the stock (all lines or none: 409 if one lacks stock) and gives the
    // name and price to copy into the order. The cart stays locked until the commit, so a double click on
    // "order" places only one order
    private OrderDTO place(String email, Attempt attempt) {
        Cart cart = cartRepository.findForUpdateByUserEmail(email)
                .orElseThrow(OrderPlacement::emptyCart);
        dropDeletedProducts(cart);
        if (cart.getItems().isEmpty()) {
            throw emptyCart();
        }
        List<StockLine> lines = cart.getItems().stream()
                .map(item -> new StockLine(item.getProductId(), item.getQuantity()))
                .toList();
        List<ReservedItem> reserved = reserve(attempt, lines);
        Order order = new Order(email);
        order.setReservationId(attempt.reservationId);
        reserved.forEach(order::addItem);
        Order saved = orderRepository.saveAndFlush(order);
        cart.getItems().clear(); // orphanRemoval deletes the cart lines
        events.placed(saved);
        if (!pendingReservations.confirm(attempt.reservationId)) {
            throw new ServiceUnavailableException("Product service"); // took too long: released by the sweeper
        }
        return mapper.toDto(saved);
    }

    private List<ReservedItem> reserve(Attempt attempt, List<StockLine> lines) {
        attempt.state = State.UNKNOWN;
        try {
            List<ReservedItem> reserved = productClient.reserve(attempt.reservationId, lines);
            attempt.state = State.RESERVED;
            return reserved;
        } catch (ServiceUnavailableException e) {
            throw e; // the units may have been taken all the same
        } catch (ResponseStatusException e) {
            attempt.state = State.NOTHING_HELD; // 404 or 409: an answer, nothing was taken
            throw e;
        }
    }

    // Best effort, the original failure is what the user gets: anything left open is swept later
    private void undo(Attempt attempt) {
        if (attempt.state == State.UNKNOWN) {
            return; // product-service is down or slow: asking again now would make the user wait for nothing
        }
        try {
            if (attempt.state == State.RESERVED) {
                productClient.release(attempt.reservationId);
            }
            pendingReservations.close(attempt.reservationId);
        } catch (RuntimeException e) {
            log.warn("Reservation {} not released now, the sweeper will do it", attempt.reservationId, e);
        }
    }

    // A product deleted in product-service since it was added simply leaves the cart, as the cart shows it
    private void dropDeletedProducts(Cart cart) {
        Map<Long, ProductInfo> products = productClient.findAll(cart.getProductIds());
        cart.getItems().removeIf(item -> !products.containsKey(item.getProductId()));
    }

    private static ResponseStatusException emptyCart() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cart is empty");
    }

    private enum State {
        NOTHING_HELD,
        RESERVED,
        UNKNOWN     // asked, no answer
    }

    private static final class Attempt {

        private final UUID reservationId;
        private State state = State.NOTHING_HELD;

        private Attempt(UUID reservationId) {
            this.reservationId = reservationId;
        }
    }
}
