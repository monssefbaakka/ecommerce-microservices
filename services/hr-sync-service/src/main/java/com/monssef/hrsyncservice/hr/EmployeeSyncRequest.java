package com.monssef.hrsyncservice.hr;

import java.time.LocalDate;

/**
 * The body of PUT /internal/employees/{employeeNumber} of hr-service: an employee as read in SAP SuccessFactors.
 * The department comes by its code (and its name, used only when hr-service makes it), the position by its title,
 * the manager by their number. hr-service checks every field again (EmployeeSyncRequest there).
 *
 * @param managerNumber   null at the top of the organization
 * @param terminationDate set when the employee has left in SAP: their last day
 */
public record EmployeeSyncRequest(String firstName, String lastName, String email, LocalDate hireDate,
                                  String departmentCode, String departmentName, String positionTitle,
                                  String managerNumber, LocalDate terminationDate) {
}
