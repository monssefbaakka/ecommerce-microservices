package com.monssef.paymentservice.payment;

import com.monssef.paymentservice.common.BusinessMetrics;
import com.monssef.paymentservice.common.ResourceNotFoundException;
import com.monssef.paymentservice.order.OrderClient;
import com.monssef.paymentservice.order.OrderSummary;
import com.monssef.paymentservice.payment.dto.PaymentDTO;
import com.monssef.paymentservice.payment.dto.PaymentRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Payments of the logged-in user's orders. The email always comes from the JWT,
 * so a user can only ever pay their own orders or read their own payments.
 * Short transactions only: none is open during a call to order-service or to the card network.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentService {

    private static final int RECOVERY_BATCH_SIZE = 100;

    // A payment in one of these states forbids another one of the same order
    private static final Set<PaymentStatus> ACTIVE = EnumSet.of(PaymentStatus.INITIATED, PaymentStatus.SUCCEEDED);

    private final OrderClient orderClient;
    private final OrderPaymentLock orderPaymentLock;
    private final PaymentRepository paymentRepository;
    private final CardProcessor cardProcessor;
    private final PaymentEvents events;
    private final PaymentMapper mapper;
    private final BusinessMetrics metrics;
    private final TransactionTemplate transactions;

    // Charges the order total. The payment is committed before the card is charged, under an id the card network
    // knows it by: whatever crashes after that, PaymentRecovery finds out what happened. A success tells
    // order-service with an event; if the order was cancelled meanwhile, the answer is a refund
    public PaymentDTO pay(String email, PaymentRequest request) {
        Long orderId = request.getOrderId();
        OrderSummary order = orderClient.find(orderId); // 404 if unknown, 503 if order-service is down
        if (!order.belongsTo(email)) {
            throw new ResourceNotFoundException("Order", orderId); // someone else's order looks unknown
        }
        if (!order.isPending()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Order %d is %s, only a PENDING order can be paid".formatted(orderId, order.status()));
        }
        Payment payment = transactions.execute(status -> initiate(order, request.getCardNumber()));
        ChargeStatus charge = cardProcessor.charge(payment.getId(), request.getCardNumber(), payment.getAmount());
        return settle(payment.getId(), charge);
    }

    // Two payments of one order run one after the other (advisory lock held until the commit), and the second
    // one finds the first (409): a double click never charges twice, even before the order is PAID
    private Payment initiate(OrderSummary order, String cardNumber) {
        orderPaymentLock.lock(order.id());
        paymentRepository.findFirstByOrderIdAndStatusIn(order.id(), ACTIVE).ifPresent(active -> {
            throw new ResponseStatusException(HttpStatus.CONFLICT, active.getStatus() == PaymentStatus.SUCCEEDED
                    ? "Order %d is already paid".formatted(order.id())
                    : "Order %d has a payment in progress".formatted(order.id()));
        });
        return paymentRepository.saveAndFlush(new Payment(order, cardNumber, PaymentStatus.INITIATED));
    }

    // Records what became of the charge, once: settled already (by PaymentRecovery), it stays as it is
    public PaymentDTO settle(Long id, ChargeStatus charge) {
        return transactions.execute(status -> {
            Payment payment = lock(id);
            if (payment.getStatus() == PaymentStatus.INITIATED) {
                payment.setStatus(switch (charge) {
                    case ACCEPTED -> PaymentStatus.SUCCEEDED;
                    case DECLINED -> PaymentStatus.DECLINED;
                    case VOIDED -> PaymentStatus.FAILED;
                    case REFUNDED -> PaymentStatus.REFUNDED;
                });
                if (payment.getStatus() == PaymentStatus.SUCCEEDED) {
                    events.succeeded(payment);
                }
                metrics.paymentRecorded(payment.getStatus());
            }
            return mapper.toDto(payment);
        });
    }

    // Gives the money back: the order of the payment could not be paid any more. The card network makes a refund
    // once, the payment becomes REFUNDED once: safe to repeat
    public void refund(Long id, String reason) {
        cardProcessor.refund(id);
        transactions.executeWithoutResult(status -> {
            Payment payment = lock(id);
            if (payment.getStatus() == PaymentStatus.SUCCEEDED) {
                payment.setStatus(PaymentStatus.REFUNDED);
                events.refunded(payment, reason);
                metrics.paymentRecorded(PaymentStatus.REFUNDED);
                log.info("Payment {} of order {} refunded: {}", id, payment.getOrderId(), reason);
            }
        });
    }

    // For PaymentRecovery, oldest first
    public List<Long> findInitiatedBefore(Instant deadline) {
        return paymentRepository.findIdsByStatusCreatedBefore(PaymentStatus.INITIATED, deadline,
                PageRequest.of(0, RECOVERY_BATCH_SIZE));
    }

    public Page<PaymentDTO> findAll(String email, Pageable pageable) {
        return paymentRepository.findByUserEmail(email, pageable).map(mapper::toDto);
    }

    // 404 also when the payment exists but belongs to someone else: no way to probe other ids
    public PaymentDTO findById(String email, Long id) {
        return paymentRepository.findByIdAndUserEmail(id, email)
                .map(mapper::toDto)
                .orElseThrow(() -> new ResourceNotFoundException("Payment", id));
    }

    private Payment lock(Long id) {
        return paymentRepository.findForUpdateById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Payment", id));
    }
}
