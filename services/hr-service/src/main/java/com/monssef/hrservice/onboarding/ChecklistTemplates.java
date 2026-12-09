package com.monssef.hrservice.onboarding;

import com.monssef.hrservice.employee.Employee;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

/**
 * The tasks each checklist is made of, from hr.onboarding in application.yml (OnboardingConfig), and the checklist
 * of an employee made from them. Pure: no database, no clock.
 */
public class ChecklistTemplates {

    private final Map<TaskType, List<TaskTemplate>> templates;

    public ChecklistTemplates(List<TaskTemplate> onboarding, List<TaskTemplate> offboarding) {
        this.templates = Map.of(TaskType.ONBOARDING, List.copyOf(onboarding),
                TaskType.OFFBOARDING, List.copyOf(offboarding));
    }

    public List<TaskTemplate> of(TaskType type) {
        return templates.get(type);
    }

    /**
     * The checklist of the given type for an employee, in the order of the configuration: each task due
     * {@code dueInDays} calendar days after {@code from} (before it when negative).
     *
     * @param from the hire date for ONBOARDING, the termination date for OFFBOARDING
     */
    public List<OnboardingTask> checklist(Employee employee, TaskType type, LocalDate from) {
        List<TaskTemplate> tasks = of(type);
        return IntStream.range(0, tasks.size())
                .mapToObj(i -> OnboardingTask.of(employee, type, i, tasks.get(i).label(),
                        from.plusDays(tasks.get(i).dueInDays())))
                .toList();
    }

    /**
     * @param label     what is to be done, 200 characters at most
     * @param dueInDays days after the date the checklist starts from; negative: before it
     */
    public record TaskTemplate(String label, int dueInDays) {
    }
}
