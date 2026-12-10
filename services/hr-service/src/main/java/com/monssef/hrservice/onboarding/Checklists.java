package com.monssef.hrservice.onboarding;

import com.monssef.hrservice.employee.Employee;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Makes the checklists of an employee, in the transaction that creates them or makes them leave: the checklist
 * exists exactly when the change commits. Once of each type: the unique key of V12 refuses a second one.
 */
@Component
@RequiredArgsConstructor
public class Checklists {

    private final OnboardingTaskRepository repository;
    private final ChecklistTemplates templates;

    // Due from the hire date
    @Transactional(propagation = Propagation.MANDATORY)
    public void onboard(Employee employee) {
        repository.saveAll(templates.checklist(employee, TaskType.ONBOARDING, employee.getHireDate()));
    }

    // Due from the termination date: the employee has left already
    @Transactional(propagation = Propagation.MANDATORY)
    public void offboard(Employee employee) {
        if (employee.getTerminationDate() == null) {
            throw new IllegalStateException("Employee %d has not left".formatted(employee.getId()));
        }
        repository.saveAll(templates.checklist(employee, TaskType.OFFBOARDING, employee.getTerminationDate()));
    }
}
