package com.monssef.hrservice.contract;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;

public interface ContractRepository extends JpaRepository<Contract, Long> {

    // The most recent first
    List<Contract> findByEmployeeIdOrderByStartDateDesc(Long employeeId);

    boolean existsByEmployeeIdAndStartDateBefore(Long employeeId, LocalDate date);
}
