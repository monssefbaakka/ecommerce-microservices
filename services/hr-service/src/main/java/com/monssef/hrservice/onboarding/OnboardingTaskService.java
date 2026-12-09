package com.monssef.hrservice.onboarding;

import com.monssef.hrservice.auth.CurrentUser;
import com.monssef.hrservice.common.ResourceNotFoundException;
import com.monssef.hrservice.employee.Employee;
import com.monssef.hrservice.employee.EmployeeService;
import com.monssef.hrservice.onboarding.dto.OnboardingTaskDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.util.Comparator;
import java.util.List;

/**
 * The checklists of the employees. HR_ADMIN reads and ticks every task, a MANAGER those of the employees they manage
 * directly (they prepare the arrival and the departure of their team), an employee reads their own. Someone the
 * employee is hidden from gets a 404, as for their record.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OnboardingTaskService {

    // Onboarding first, each checklist in the order of the configuration
    private static final Comparator<OnboardingTask> CHECKLIST_ORDER =
            Comparator.comparing(OnboardingTask::getType).thenComparingInt(OnboardingTask::getSortOrder);

    private final OnboardingTaskRepository repository;
    private final EmployeeService employeeService;
    private final OnboardingTaskMapper mapper;
    private final Clock clock;

    // The tasks of an employee the caller may read (EmployeeService.findVisibleEntity); type null: both checklists
    public List<OnboardingTaskDTO> findByEmployee(CurrentUser viewer, Long employeeId, TaskType type) {
        return tasks(employeeService.findVisibleEntity(viewer, employeeId).getId(), type);
    }

    // The caller's own tasks
    public List<OnboardingTaskDTO> findMine(String email, TaskType type) {
        return tasks(employeeService.findOwnRecord(email).getId(), type);
    }

    /**
     * Ticks or unticks a task of an employee, for HR_ADMIN or the employee's direct manager. Not the employee
     * themselves, even a MANAGER: the tasks are done for them. Ticking a task already done keeps who did it first.
     */
    @Transactional
    public OnboardingTaskDTO setDone(CurrentUser viewer, Long employeeId, Long taskId, boolean done) {
        Employee employee = employeeService.findVisibleEntity(viewer, employeeId);
        if (!viewer.hrAdmin() && !isDirectManager(viewer, employee)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Only HR_ADMIN or the manager of employee %d ticks their tasks".formatted(employeeId));
        }
        OnboardingTask task = repository.findByIdAndEmployeeId(taskId, employeeId)
                .orElseThrow(() -> new ResourceNotFoundException("Task %d of employee %d not found"
                        .formatted(taskId, employeeId)));
        if (done) {
            task.markDone(viewer.email(), clock.instant());
        } else {
            task.markNotDone();
        }
        return mapper.toDto(task); // saved by dirty checking
    }

    private List<OnboardingTaskDTO> tasks(Long employeeId, TaskType type) {
        List<OnboardingTask> tasks = type == null
                ? repository.findByEmployeeIdOrderBySortOrderAsc(employeeId)
                : repository.findByEmployeeIdAndTypeOrderBySortOrderAsc(employeeId, type);
        return tasks.stream().sorted(CHECKLIST_ORDER).map(mapper::toDto).toList();
    }

    private static boolean isDirectManager(CurrentUser viewer, Employee employee) {
        return employee.getManager() != null && employee.getManager().getEmail().equalsIgnoreCase(viewer.email());
    }
}
