package com.monssef.hrservice.employee;

import com.monssef.hrservice.department.Department;
import com.monssef.hrservice.employee.dto.EmployeeRequest;
import com.monssef.hrservice.position.Position;

import java.time.LocalDate;

// Entities and requests for the unit tests, without a database
public final class EmployeeFixtures {

    private EmployeeFixtures() {
    }

    public static Position position(Long id) {
        Department department = new Department();
        department.setId(10L);
        department.setCode("FIN");
        department.setName("Finance");
        Position position = new Position();
        position.setId(id);
        position.setTitle("Accountant");
        position.setDepartment(department);
        return position;
    }

    public static Employee employee(Long id, String email, Employee manager) {
        Employee employee = new Employee();
        employee.setId(id);
        employee.setEmployeeNumber("E-" + id);
        employee.setFirstName("First" + id);
        employee.setLastName("Last" + id);
        employee.setEmail(email);
        employee.setHireDate(LocalDate.of(2024, 1, 1));
        employee.setPosition(position(3L));
        employee.setManager(manager);
        return employee;
    }

    public static EmployeeRequest request(String employeeNumber, String email, Long managerId) {
        return EmployeeRequest.builder()
                .employeeNumber(employeeNumber)
                .firstName("Amina")
                .lastName("Benali")
                .email(email)
                .hireDate(LocalDate.of(2024, 9, 1))
                .positionId(3L)
                .managerId(managerId)
                .build();
    }
}
