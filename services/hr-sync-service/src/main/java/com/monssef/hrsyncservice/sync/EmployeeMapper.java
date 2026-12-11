package com.monssef.hrsyncservice.sync;

import com.monssef.hrsyncservice.hr.EmployeeSyncRequest;
import com.monssef.hrsyncservice.sap.SapEmployee;
import com.monssef.hrsyncservice.sap.SapReferenceData;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.regex.Pattern;

/**
 * Turns an employment of SAP SuccessFactors into the employee hr-service expects. The field by field mapping is in
 * docs/sap-integration.md. What hr-service needs and SAP does not give stops the employee here, with a message for
 * the sync log; the other checks (lengths, email format, unique email) are hr-service's.
 */
@Component
@RequiredArgsConstructor
public class EmployeeMapper {

    // The value of EmpJob.managerId at the top of the organization
    static final String NO_MANAGER = "NO_MANAGER";

    // The rule of the employee number in hr-service
    private static final Pattern EMPLOYEE_NUMBER = Pattern.compile("[A-Za-z0-9_-]{1,20}");

    private final SapReferenceData reference;

    public MappedEmployee map(SapEmployee employee) {
        String number = employee.userId();
        if (number == null) {
            throw new InvalidEmployeeException("An employment of SAP has no userId");
        }
        if (!EMPLOYEE_NUMBER.matcher(number).matches()) {
            throw new InvalidEmployeeException(
                    "userId %s is not an employee number of hr-service (letters, digits, - and _, 20 at most)"
                            .formatted(number));
        }
        String departmentCode = required(employee.departmentCode(), number, "department (EmpJob.department)");
        String jobCode = required(employee.jobCode(), number, "job code (EmpJob.jobCode)");
        EmployeeSyncRequest request = new EmployeeSyncRequest(
                required(employee.firstName(), number, "first name (PerPersonal.firstName)"),
                required(employee.lastName(), number, "last name (PerPersonal.lastName)"),
                required(employee.email(), number, "email (User.email)"),
                required(employee.startDate(), number, "hire date (EmpEmployment.startDate)"),
                departmentCode,
                found(reference.departmentName(departmentCode), number, "department", departmentCode),
                found(reference.jobTitle(jobCode), number, "job code", jobCode),
                manager(employee.managerId()),
                employee.endDate());
        return new MappedEmployee(number, request);
    }

    private static String manager(String managerId) {
        return managerId == null || NO_MANAGER.equalsIgnoreCase(managerId) ? null : managerId;
    }

    private static <T> T required(T value, String number, String field) {
        if (value == null) {
            throw new InvalidEmployeeException("Employee %s has no %s in SAP".formatted(number, field));
        }
        return value;
    }

    private static String found(String name, String number, String what, String code) {
        if (name == null) {
            throw new InvalidEmployeeException("Employee %s: %s %s is unknown in SAP".formatted(number, what, code));
        }
        return name;
    }

    // employeeNumber: the userId of SAP
    public record MappedEmployee(String employeeNumber, EmployeeSyncRequest request) {
    }
}
