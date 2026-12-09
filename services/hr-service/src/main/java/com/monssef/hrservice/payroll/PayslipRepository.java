package com.monssef.hrservice.payroll;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PayslipRepository extends JpaRepository<Payslip, Long> {

    // Employee and contract in the same query: the DTO and the PDF show their details
    @EntityGraph(attributePaths = {"employee", "contract"})
    Optional<Payslip> findByEmployeeIdAndYearAndMonth(Long employeeId, int year, int month);

    boolean existsByEmployeeIdAndYearAndMonth(Long employeeId, int year, int month);

    // The most recent first
    @EntityGraph(attributePaths = {"employee", "contract"})
    List<Payslip> findByEmployeeIdOrderByYearDescMonthDesc(Long employeeId);
}
