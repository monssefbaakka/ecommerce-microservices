package com.monssef.hrservice.onboarding;

import com.monssef.hrservice.employee.Employee;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;

import static com.monssef.hrservice.employee.EmployeeFixtures.employee;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class ChecklistsTest {

    @Mock
    private OnboardingTaskRepository repository;

    private final ChecklistTemplates templates = new ChecklistTemplates(
            List.of(new ChecklistTemplates.TaskTemplate("Préparer le poste", -1),
                    new ChecklistTemplates.TaskTemplate("Accueillir l'employé", 0)),
            List.of(new ChecklistTemplates.TaskTemplate("Récupérer le badge", 0)));

    private final Employee amina = employee(2L, "amina@example.com", null); // hired on 2024-01-01

    @Test
    void onboard_shouldSaveTheOnboardingChecklist_dueFromTheHireDate() {
        new Checklists(repository, templates).onboard(amina);

        assertThat(saved()).extracting(OnboardingTask::getType, OnboardingTask::getDueDate).containsExactly(
                tuple(TaskType.ONBOARDING, LocalDate.of(2023, 12, 31)),
                tuple(TaskType.ONBOARDING, LocalDate.of(2024, 1, 1)));
    }

    @Test
    void offboard_shouldSaveTheOffboardingChecklist_dueFromTheTerminationDate() {
        amina.terminate(LocalDate.of(2030, 6, 30));

        new Checklists(repository, templates).offboard(amina);

        assertThat(saved()).singleElement().satisfies(task -> {
            assertThat(task.getType()).isEqualTo(TaskType.OFFBOARDING);
            assertThat(task.getLabel()).isEqualTo("Récupérer le badge");
            assertThat(task.getDueDate()).isEqualTo(LocalDate.of(2030, 6, 30));
        });
    }

    @Test
    void offboard_shouldRefuseAnEmployeeWhoHasNotLeft() {
        assertThatThrownBy(() -> new Checklists(repository, templates).offboard(amina))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Employee 2 has not left");
        verify(repository, never()).saveAll(any());
    }

    @SuppressWarnings("unchecked")
    private List<OnboardingTask> saved() {
        ArgumentCaptor<List<OnboardingTask>> captor = ArgumentCaptor.forClass(List.class);
        verify(repository).saveAll(captor.capture());
        return captor.getValue();
    }
}
