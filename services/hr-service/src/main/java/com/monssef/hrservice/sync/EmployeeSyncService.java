package com.monssef.hrservice.sync;

import com.monssef.hrservice.department.Department;
import com.monssef.hrservice.department.DepartmentRepository;
import com.monssef.hrservice.employee.Employee;
import com.monssef.hrservice.employee.EmployeeRepository;
import com.monssef.hrservice.employee.EmployeeService;
import com.monssef.hrservice.employee.dto.EmployeeRequest;
import com.monssef.hrservice.position.Position;
import com.monssef.hrservice.position.PositionRepository;
import com.monssef.hrservice.sync.dto.EmployeeSyncRequest;
import com.monssef.hrservice.sync.dto.EmployeeSyncResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * Creates or updates an employee from SAP SuccessFactors, by their number: SAP is the reference for who works in
 * the company, hr-service for the rest (contracts, leaves, payroll). Goes through EmployeeService, so an imported
 * employee is checked like one typed by HR (unique email, a manager who is active and not in a loop, a hire date
 * not after a contract) and gets the same checklists and events.
 * <p>
 * One transaction per employee: a department or a position made for an employee that is then refused is not kept.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EmployeeSyncService {

    private final EmployeeRepository employees;
    private final EmployeeService employeeService;
    private final DepartmentRepository departments;
    private final PositionRepository positions;

    @Transactional
    public EmployeeSyncResult upsert(String employeeNumber, EmployeeSyncRequest request) {
        Optional<Employee> existing = employees.findByEmployeeNumber(employeeNumber);
        if (existing.isEmpty()) {
            return create(employeeNumber, request);
        }
        Employee employee = existing.get();
        if (!employee.isActive()) {
            if (request.getTerminationDate() == null) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Employee %s has left the company: a return is not synchronized".formatted(employeeNumber));
            }
            return result(employee, SyncOutcome.UNCHANGED); // left on both sides, the date of hr-service stays
        }
        Position position = findOrCreatePosition(request);
        Long managerId = managerId(request.getManagerNumber());
        boolean changed = differs(employee, request, position, managerId);
        if (changed) {
            employeeService.update(employee.getId(), toRequest(employeeNumber, request, position, managerId, employee));
        }
        if (request.getTerminationDate() != null) {
            employeeService.terminate(employee.getId(), request.getTerminationDate());
            log.info("Employee {} terminated from SAP", employeeNumber);
            return result(employee, SyncOutcome.TERMINATED);
        }
        return result(employee, changed ? SyncOutcome.UPDATED : SyncOutcome.UNCHANGED);
    }

    private EmployeeSyncResult create(String employeeNumber, EmployeeSyncRequest request) {
        if (request.getTerminationDate() != null) {
            return new EmployeeSyncResult(null, employeeNumber, SyncOutcome.SKIPPED);
        }
        Position position = findOrCreatePosition(request);
        Long managerId = managerId(request.getManagerNumber());
        Long id = employeeService.create(toRequest(employeeNumber, request, position, managerId, null)).getId();
        log.info("Employee {} created from SAP", employeeNumber);
        return new EmployeeSyncResult(id, employeeNumber, SyncOutcome.CREATED);
    }

    // The department by its code, the position by its title in it: each made when missing
    private Position findOrCreatePosition(EmployeeSyncRequest request) {
        Department department = findOrCreateDepartment(request);
        String title = request.getPositionTitle().trim();
        return positions.findByDepartmentIdAndTitleIgnoreCase(department.getId(), title).orElseGet(() -> {
            Position position = new Position();
            position.setTitle(title);
            position.setDepartment(department);
            log.info("Position \"{}\" of department {} created from SAP", title, department.getCode());
            return positions.save(position);
        });
    }

    private Department findOrCreateDepartment(EmployeeSyncRequest request) {
        String code = request.getDepartmentCode().trim().toUpperCase(Locale.ROOT); // stored in upper case
        return departments.findByCode(code).orElseGet(() -> {
            String name = request.getDepartmentName().trim();
            if (departments.existsByNameIgnoreCase(name)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Department code %s is new, but another department already has the name %s"
                                .formatted(code, name));
            }
            Department department = new Department();
            department.setCode(code);
            department.setName(name);
            log.info("Department {} created from SAP", code);
            return departments.save(department);
        });
    }

    // The manager must already be here: the sync sends them first, or again once they are
    private Long managerId(String managerNumber) {
        if (managerNumber == null || managerNumber.isBlank()) {
            return null;
        }
        return employees.findByEmployeeNumber(managerNumber)
                .map(Employee::getId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,
                        "Manager %s is not known yet".formatted(managerNumber)));
    }

    private boolean differs(Employee employee, EmployeeSyncRequest request, Position position, Long managerId) {
        Long currentManagerId = employee.getManager() == null ? null : employee.getManager().getId();
        return !employee.getFirstName().equals(request.getFirstName())
                || !employee.getLastName().equals(request.getLastName())
                || !employee.getEmail().equals(request.getEmail())
                || !employee.getHireDate().equals(request.getHireDate())
                || !employee.getPosition().getId().equals(position.getId())
                || !Objects.equals(currentManagerId, managerId);
    }

    // current: null on a creation; otherwise its phone and dependents, which SAP does not give, are kept
    private EmployeeRequest toRequest(String employeeNumber, EmployeeSyncRequest request, Position position,
                                      Long managerId, Employee current) {
        return EmployeeRequest.builder()
                .employeeNumber(employeeNumber)
                .firstName(request.getFirstName())
                .lastName(request.getLastName())
                .email(request.getEmail())
                .hireDate(request.getHireDate())
                .positionId(position.getId())
                .managerId(managerId)
                .phone(current == null ? null : current.getPhone())
                .dependents(current == null ? null : current.getDependents())
                .build();
    }

    private EmployeeSyncResult result(Employee employee, SyncOutcome outcome) {
        return new EmployeeSyncResult(employee.getId(), employee.getEmployeeNumber(), outcome);
    }
}
