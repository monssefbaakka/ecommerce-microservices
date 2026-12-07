package com.monssef.hrservice.position;

import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PositionRepository extends JpaRepository<Position, Long> {

    boolean existsByDepartmentIdAndTitleIgnoreCase(Long departmentId, String title);

    // The department comes in the same query: the DTO shows its name
    @EntityGraph(attributePaths = "department")
    List<Position> findAllBy(Sort sort);

    @EntityGraph(attributePaths = "department")
    List<Position> findByDepartmentId(Long departmentId, Sort sort);
}
