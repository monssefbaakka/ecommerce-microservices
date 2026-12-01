package com.monssef.paymentservice.payment;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    // Only the payments of the user's own orders, by the email copied at payment time
    Page<Payment> findByUserEmail(String email, Pageable pageable);

    Optional<Payment> findByIdAndUserEmail(Long id, String email);

    Optional<Payment> findFirstByOrderIdAndStatusIn(Long orderId, Collection<PaymentStatus> statuses);

    // Row lock until the end of the transaction: a payment is settled or refunded once
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Payment p WHERE p.id = :id")
    Optional<Payment> findForUpdateById(@Param("id") Long id);

    @Query("SELECT p.id FROM Payment p WHERE p.status = :status AND p.createdAt < :before ORDER BY p.createdAt, p.id")
    List<Long> findIdsByStatusCreatedBefore(@Param("status") PaymentStatus status,
                                            @Param("before") Instant before,
                                            Pageable page);
}
