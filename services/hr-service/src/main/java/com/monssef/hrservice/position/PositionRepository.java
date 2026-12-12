package com.monssef.hrservice.position;

import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PositionRepository extends JpaRepository<Position, Long> {

    boolean existsByDepartmentIdAndTitleIgnoreCase(Long departmentId, String title);

    // The SAP sync finds a position by its title within its department: served by the unique index of V2
    Optional<Position> findByDepartmentIdAndTitleIgnoreCase(Long departmentId, String title);

    // The department comes in the same query: the DTO shows its name
    @EntityGraph(attributePaths = "department")
    List<Position> findAllBy(Sort sort);

    @EntityGraph(attributePaths = "department")
    List<Position> findByDepartmentId(Long departmentId, Sort sort);
}
