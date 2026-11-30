package com.monssef.productservice.stock;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface StockReservationRepository extends JpaRepository<StockReservation, UUID> {

    // 1 if inserted, 0 if the id exists. Two calls with the same id run one after the other: the second
    // one waits here for the commit of the first (or inserts, if the first one rolled back)
    @Modifying
    @Query(value = "INSERT INTO stock_reservations (id, status, created_at) VALUES (:id, :status, now()) "
            + "ON CONFLICT (id) DO NOTHING", nativeQuery = true)
    int insertIfAbsent(@Param("id") UUID id, @Param("status") String status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM StockReservation r WHERE r.id = :id")
    Optional<StockReservation> findForUpdateById(@Param("id") UUID id);
}
