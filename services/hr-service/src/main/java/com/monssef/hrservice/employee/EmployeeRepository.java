package com.monssef.hrservice.employee;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface EmployeeRepository extends JpaRepository<Employee, Long> {

    // Position, department and manager in the same query: the DTO shows their names
    @EntityGraph(attributePaths = {"position", "position.department", "manager"})
    @Query("""
            SELECT e FROM Employee e
            WHERE (:departmentId IS NULL OR e.position.department.id = :departmentId)
              AND (:status IS NULL OR e.status = :status)
              AND (:managerId IS NULL OR e.manager.id = :managerId)
              AND upper(concat(e.firstName, ' ', e.lastName, ' ', e.employeeNumber)) LIKE upper(concat('%', :search, '%'))
            """)
    Page<Employee> search(@Param("departmentId") Long departmentId, @Param("status") EmployeeStatus status,
                          @Param("managerId") Long managerId, @Param("search") String search, Pageable pageable);

    // upper(email) = upper(?): served by the unique index of V3
    @EntityGraph(attributePaths = {"position", "position.department", "manager"})
    Optional<Employee> findByEmailIgnoreCase(String email);

    boolean existsByEmployeeNumber(String employeeNumber);

    // The SAP sync finds an employee by their number, the key both sides share
    @EntityGraph(attributePaths = {"position", "position.department", "manager"})
    Optional<Employee> findByEmployeeNumber(String employeeNumber);

    boolean existsByEmailIgnoreCase(String email);

    long countByManagerIdAndStatus(Long managerId, EmployeeStatus status);

    // SELECT ... FOR UPDATE: the contracts of one employee are checked and changed one transaction at a time
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT e FROM Employee e WHERE e.id = :id")
    Optional<Employee> findForUpdateById(@Param("id") Long id);
}
