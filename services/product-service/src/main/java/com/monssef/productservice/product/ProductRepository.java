package com.monssef.productservice.product;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ProductRepository extends JpaRepository<Product, Long> {

    // Search and filter of GET /api/products, each with paging and sorting
    Page<Product> findByNameContainingIgnoreCase(String name, Pageable pageable);

    Page<Product> findByCategoryId(Long categoryId, Pageable pageable);

    Page<Product> findByNameContainingIgnoreCaseAndCategoryId(String name, Long categoryId, Pageable pageable);

    // Same lock as findAllForUpdate below, on one product, for its changes by an ADMIN: Hibernate writes every
    // column of a changed row, so without it the stock read here would overwrite a reservation made meanwhile
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Product p WHERE p.id = :id")
    Optional<Product> findForUpdateById(@Param("id") Long id);

    // Row locks (SELECT ... FOR UPDATE) held until the end of the transaction, always taken in id order:
    // two reservations of the same product run one after the other, and never wait on each other forever
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Product p WHERE p.id IN :ids ORDER BY p.id")
    List<Product> findAllForUpdate(@Param("ids") Collection<Long> ids);
}
