package com.monssef.hrsyncservice.export;

import java.time.LocalDate;

/**
 * The fields of employee.created (hr-service, EmployeeEvents) hr-sync-service reads; the others are ignored.
 * departmentCode and managerEmployeeNumber were added to version 1 for this service.
 *
 * @param managerEmployeeNumber null at the top of the organization
 */
public record EmployeeCreated(int eventVersion, String employeeNumber, String employeeEmail, String employeeFirstName,
                              String employeeLastName, LocalDate hireDate, String positionTitle, String departmentCode,
                              String managerEmployeeNumber) {

    // The version this service reads: another one may have changed a field it relies on
    public static final int VERSION = 1;
}
