package com.monssef.hrservice.employee;

import com.monssef.hrservice.messaging.Outbox;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDate;

/**
 * The events of an employee's arrival and departure: read by notification-service (an email to the employee), later
 * by the services that give or take away their access. No salary, phone nor dependents in them: what the readers
 * need to know who the employee is, nothing more.
 * <p>
 * Versioned: eventVersion says which shape of the payload a reader gets. A field is added without changing it;
 * renaming or removing a field, or changing what it means, makes the next version, which a reader can then tell apart.
 */
@Component
@RequiredArgsConstructor
public class EmployeeEvents {

    public static final String CREATED = "employee.created";
    public static final String TERMINATED = "employee.terminated";

    public static final int VERSION = 1;

    private final Outbox outbox;

    // In the transaction of the creation: published only if it commits
    public void created(Employee employee) {
        outbox.append(CREATED, new EmployeeCreatedEvent(
                VERSION,
                employee.getId(),
                employee.getEmployeeNumber(),
                employee.getEmail(),
                employee.getFirstName(),
                employee.getLastName(),
                employee.getHireDate(),
                employee.getPosition().getId(),
                employee.getPosition().getTitle(),
                employee.getPosition().getDepartment().getId(),
                employee.getPosition().getDepartment().getName(),
                employee.getManager() == null ? null : employee.getManager().getId(),
                employee.getPosition().getDepartment().getCode(),
                employee.getManager() == null ? null : employee.getManager().getEmployeeNumber()));
    }

    // In the transaction of the termination
    public void terminated(Employee employee) {
        outbox.append(TERMINATED, new EmployeeTerminatedEvent(
                VERSION,
                employee.getId(),
                employee.getEmployeeNumber(),
                employee.getEmail(),
                employee.getFirstName(),
                employee.getLastName(),
                employee.getTerminationDate()));
    }

    // managerId and managerEmployeeNumber: null at the top of the organization. departmentCode and
    // managerEmployeeNumber were added for hr-sync-service, which writes the employee to SAP by code and number:
    // an added field, still version 1
    public record EmployeeCreatedEvent(int eventVersion, Long employeeId, String employeeNumber, String employeeEmail,
                                       String employeeFirstName, String employeeLastName, LocalDate hireDate,
                                       Long positionId, String positionTitle, Long departmentId, String departmentName,
                                       Long managerId, String departmentCode, String managerEmployeeNumber) {
    }

    // terminationDate: their last day in the company
    public record EmployeeTerminatedEvent(int eventVersion, Long employeeId, String employeeNumber,
                                          String employeeEmail, String employeeFirstName, String employeeLastName,
                                          LocalDate terminationDate) {
    }
}
