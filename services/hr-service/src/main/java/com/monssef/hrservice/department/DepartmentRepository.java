package com.monssef.hrservice.department;

import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DepartmentRepository extends JpaRepository<Department, Long> {

    boolean existsByCode(String code);

    // The SAP sync finds a department by its code, already in upper case
    Optional<Department> findByCode(String code);

    boolean existsByNameIgnoreCase(String name);

    List<Department> findAll(Sort sort);
}
