package com.monssef.hrsyncservice.sap;

import java.time.LocalDate;

/**
 * An employment as read in SAP SuccessFactors: EmpEmployment with the User (email), the PerPersonal of the PerPerson
 * (names) and the current EmpJob (department, job code, manager). Raw values of SAP, any of them may be missing:
 * EmployeeMapper checks them and turns them into what hr-service expects.
 *
 * @param userId         the user id of SAP, the employee number in hr-service
 * @param startDate      the start of the employment: the hire date
 * @param endDate        set when the employment ended: the last day
 * @param departmentCode the external code of the FODepartment of the current job
 * @param jobCode        the external code of the FOJobCode of the current job
 * @param managerId      the user id of the manager, or NO_MANAGER
 */
public record SapEmployee(String userId, String firstName, String lastName, String email, LocalDate startDate,
                          LocalDate endDate, String departmentCode, String jobCode, String managerId) {
}
