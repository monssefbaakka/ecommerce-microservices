package com.monssef.hrservice.leave;

import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface LeaveTypeRepository extends JpaRepository<LeaveType, Long> {

    boolean existsByCode(String code);

    boolean existsByNameIgnoreCase(String name);

    List<LeaveType> findAll(Sort sort);
}
