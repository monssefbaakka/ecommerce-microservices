package com.monssef.orderservice.cart;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.Optional;

public interface CartRepository extends JpaRepository<Cart, Long> {

    // With its lines, in one query: the cart can be read after the transaction, or without one
    @EntityGraph(attributePaths = "items")
    Optional<Cart> findByUserEmail(String email);

    // The same cart with a row lock (SELECT ... FOR UPDATE) held until the end of the transaction:
    // a second order from the same cart waits, then finds the cart already emptied
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Cart> findForUpdateByUserEmail(String email);
}
