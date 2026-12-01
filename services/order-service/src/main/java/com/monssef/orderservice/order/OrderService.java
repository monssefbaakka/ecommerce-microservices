package com.monssef.orderservice.order;

import com.monssef.orderservice.common.BusinessMetrics;
import com.monssef.orderservice.common.ResourceNotFoundException;
import com.monssef.orderservice.order.dto.OrderDTO;
import com.monssef.orderservice.order.dto.OrderSummaryDTO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;

/**
 * Orders of the logged-in user, once placed (OrderPlacement). Like the cart, every method for a user takes
 * the email from the JWT, so a user can only ever read or cancel their own orders.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OrderService {

    private final OrderRepository orderRepository;
    private final OrderEvents events;
    private final OrderMapper mapper;
    private final BusinessMetrics metrics;

    public Page<OrderDTO> findAll(String email, Pageable pageable) {
        return orderRepository.findByUserEmail(email, pageable).map(mapper::toDto);
    }

    // 404 also when the order exists but belongs to someone else: no way to probe other ids
    public OrderDTO findById(String email, Long id) {
        return orderRepository.findByIdAndUserEmail(id, email)
                .map(mapper::toDto)
                .orElseThrow(() -> new ResourceNotFoundException("Order", id));
    }

    // For payment-service, which checks the owner itself (the call carries a SERVICE token, not the user's)
    public OrderSummaryDTO findSummary(Long id) {
        return orderRepository.findById(id)
                .map(mapper::toSummary)
                .orElseThrow(() -> new ResourceNotFoundException("Order", id));
    }

    // The card was charged (event payment.succeeded). The row is locked until the commit: an order goes from
    // PENDING to PAID once. Cancelled or expired meanwhile, or paid by another payment, it answers with
    // order.payment-rejected, and payment-service refunds the card
    @Transactional
    public void applyPayment(PaymentSucceeded payment) {
        Order order = orderRepository.findForUpdateById(payment.orderId()).orElse(null);
        if (order != null && payment.paymentId().equals(order.getPaymentId())) {
            return; // this payment is the one that paid it
        }
        String refusal = refusal(order, payment);
        if (refusal != null) {
            log.warn("Payment {} of order {} rejected: {}", payment.paymentId(), payment.orderId(), refusal);
            events.paymentRejected(payment, refusal);
            return;
        }
        order.setStatus(OrderStatus.PAID); // saved by dirty checking
        order.setPaymentId(payment.paymentId());
        events.paid(order);
    }

    private static String refusal(Order order, PaymentSucceeded payment) {
        if (order == null) {
            return "unknown order";
        }
        if (order.getStatus() != OrderStatus.PENDING) {
            return "order is " + order.getStatus();
        }
        return order.getTotal().compareTo(payment.amount()) == 0 ? null : "wrong amount";
    }

    // The user gives up an unpaid order: it becomes CANCELLED, and the event order.cancelled gives its units back
    // in product-service. Same row lock as applyPayment: a payment and a cancellation of one order run one after
    // the other. Payment second: the card is refunded. Cancellation second: 409
    @Transactional
    public OrderDTO cancel(String email, Long id) {
        Order order = orderRepository.findForUpdateByIdAndUserEmail(id, email)
                .orElseThrow(() -> new ResourceNotFoundException("Order", id));
        if (order.getStatus() != OrderStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Order %d is %s, only a PENDING order can be cancelled".formatted(id, order.getStatus()));
        }
        cancel(order, CancelReason.CUSTOMER);
        return mapper.toDto(order);
    }

    // For PendingOrderExpiry: the unpaid orders placed before the deadline, oldest first, at most max
    public List<Long> findExpiredIds(Instant deadline, int max) {
        return orderRepository.findIdsByStatusCreatedBefore(OrderStatus.PENDING, deadline, PageRequest.of(0, max));
    }

    // Cancels one order found by findExpiredIds, in its own transaction. Checked again under the lock:
    // paid or cancelled since it was listed, it is left alone (false)
    @Transactional
    public boolean expire(Long id, Instant deadline) {
        Order order = orderRepository.findForUpdateById(id).orElse(null);
        if (order == null || order.getStatus() != OrderStatus.PENDING || !order.getCreatedAt().isBefore(deadline)) {
            return false;
        }
        cancel(order, CancelReason.EXPIRED);
        return true;
    }

    // The status and the event are committed together: the stock goes back if, and only if, the order is cancelled,
    // even with product-service down (it takes the units back once it is up again)
    private void cancel(Order order, CancelReason reason) {
        order.setStatus(OrderStatus.CANCELLED);
        events.cancelled(order, reason);
        metrics.orderCancelled(reason);
    }
}
