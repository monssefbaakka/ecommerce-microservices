package com.monssef.hrservice.department;

import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DepartmentRepository extends JpaRepository<Department, Long> {

    boolean existsByCode(String code);

    boolean existsByNameIgnoreCase(String name);

    List<Department> findAll(Sort sort);
}
