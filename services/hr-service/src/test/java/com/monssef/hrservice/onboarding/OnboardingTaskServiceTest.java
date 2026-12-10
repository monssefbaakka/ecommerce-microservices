package com.monssef.hrservice.onboarding;

import com.monssef.hrservice.auth.CurrentUser;
import com.monssef.hrservice.common.ResourceNotFoundException;
import com.monssef.hrservice.employee.Employee;
import com.monssef.hrservice.employee.EmployeeService;
import com.monssef.hrservice.onboarding.dto.OnboardingTaskDTO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static com.monssef.hrservice.employee.EmployeeFixtures.employee;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OnboardingTaskServiceTest {

    private static final Instant NOW = Instant.parse("2030-01-02T09:00:00Z");
    private static final CurrentUser HR_ADMIN = new CurrentUser("hr@example.com", true);
    private static final CurrentUser MANAGER = new CurrentUser("manager@example.com", false);

    @Mock
    private OnboardingTaskRepository repository;

    @Mock
    private EmployeeService employeeService;

    private OnboardingTaskService service;

    private final Employee manager = employee(1L, "manager@example.com", null);
    private final Employee amina = employee(2L, "amina@example.com", manager);

    @BeforeEach
    void setUp() {
        service = new OnboardingTaskService(repository, employeeService, Mappers.getMapper(OnboardingTaskMapper.class),
                Clock.fixed(NOW, ZoneId.of("Africa/Casablanca")));
    }

    // --- Reading ---

    @Test
    void findByEmployee_shouldGiveTheOnboardingFirst_inTheOrderOfEachChecklist() {
        when(employeeService.findVisibleEntity(MANAGER, 2L)).thenReturn(amina);
        when(repository.findByEmployeeIdOrderBySortOrderAsc(2L)).thenReturn(List.of(
                task(10L, TaskType.OFFBOARDING, 0, "Récupérer le badge"),
                task(11L, TaskType.ONBOARDING, 0, "Préparer le poste"),
                task(12L, TaskType.ONBOARDING, 1, "Accueillir l'employé")));

        List<OnboardingTaskDTO> tasks = service.findByEmployee(MANAGER, 2L, null);

        assertThat(tasks).extracting(OnboardingTaskDTO::getLabel)
                .containsExactly("Préparer le poste", "Accueillir l'employé", "Récupérer le badge");
        assertThat(tasks.getFirst().getEmployeeId()).isEqualTo(2L);
    }

    @Test
    void findByEmployee_shouldOnlyGiveOneChecklist_whenATypeIsAsked() {
        when(employeeService.findVisibleEntity(HR_ADMIN, 2L)).thenReturn(amina);
        when(repository.findByEmployeeIdAndTypeOrderBySortOrderAsc(2L, TaskType.OFFBOARDING))
                .thenReturn(List.of(task(10L, TaskType.OFFBOARDING, 0, "Récupérer le badge")));

        assertThat(service.findByEmployee(HR_ADMIN, 2L, TaskType.OFFBOARDING)).singleElement()
                .extracting(OnboardingTaskDTO::getType).isEqualTo(TaskType.OFFBOARDING);
    }

    @Test
    void findByEmployee_shouldThrow404_forAnEmployeeHiddenFromTheCaller() {
        when(employeeService.findVisibleEntity(MANAGER, 3L)).thenThrow(new ResourceNotFoundException("Employee", 3L));

        assertThatThrownBy(() -> service.findByEmployee(MANAGER, 3L, null))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void findMine_shouldGiveTheCallersOwnTasks() {
        when(employeeService.findOwnRecord("amina@example.com")).thenReturn(amina);
        when(repository.findByEmployeeIdOrderBySortOrderAsc(2L))
                .thenReturn(List.of(task(11L, TaskType.ONBOARDING, 0, "Préparer le poste")));

        assertThat(service.findMine("amina@example.com", null)).hasSize(1);
    }

    // --- Ticking ---

    @Test
    void setDone_shouldTickTheTask_forTheDirectManager() {
        OnboardingTask task = task(11L, TaskType.ONBOARDING, 0, "Préparer le poste");
        when(employeeService.findVisibleEntity(MANAGER, 2L)).thenReturn(amina);
        when(repository.findByIdAndEmployeeId(11L, 2L)).thenReturn(Optional.of(task));

        OnboardingTaskDTO result = service.setDone(MANAGER, 2L, 11L, true);

        assertThat(result.isDone()).isTrue();
        assertThat(result.getDoneBy()).isEqualTo("manager@example.com");
        assertThat(result.getDoneAt()).isEqualTo(NOW);
    }

    @Test
    void setDone_shouldUntickTheTask_forHrAdmin() {
        OnboardingTask task = task(11L, TaskType.ONBOARDING, 0, "Préparer le poste");
        task.markDone("manager@example.com", NOW.minusSeconds(3600));
        when(employeeService.findVisibleEntity(HR_ADMIN, 2L)).thenReturn(amina);
        when(repository.findByIdAndEmployeeId(11L, 2L)).thenReturn(Optional.of(task));

        OnboardingTaskDTO result = service.setDone(HR_ADMIN, 2L, 11L, false);

        assertThat(result.isDone()).isFalse();
        assertThat(result.getDoneBy()).isNull();
        assertThat(result.getDoneAt()).isNull();
    }

    @Test
    void setDone_shouldThrow403_onTheManagersOwnTasks() {
        when(employeeService.findVisibleEntity(MANAGER, 1L)).thenReturn(manager); // they read their own record

        assertThatThrownBy(() -> service.setDone(MANAGER, 1L, 11L, true))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN))
                .hasMessageContaining("Only HR_ADMIN or the manager of employee 1 ticks their tasks");
        verify(repository, never()).findByIdAndEmployeeId(11L, 1L);
    }

    @Test
    void setDone_shouldThrow404_forATaskOfAnotherEmployee() {
        when(employeeService.findVisibleEntity(HR_ADMIN, 2L)).thenReturn(amina);
        when(repository.findByIdAndEmployeeId(99L, 2L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.setDone(HR_ADMIN, 2L, 99L, true))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Task 99 of employee 2 not found");
    }

    private OnboardingTask task(Long id, TaskType type, int order, String label) {
        OnboardingTask task = OnboardingTask.of(amina, type, order, label, LocalDate.of(2030, 1, 1));
        ReflectionTestUtils.setField(task, "id", id);
        return task;
    }
}
