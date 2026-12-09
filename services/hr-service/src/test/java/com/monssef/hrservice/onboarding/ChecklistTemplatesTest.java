package com.monssef.hrservice.onboarding;

import com.monssef.hrservice.employee.Employee;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static com.monssef.hrservice.employee.EmployeeFixtures.employee;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

class ChecklistTemplatesTest {

    private final ChecklistTemplates templates = new ChecklistTemplates(
            List.of(new ChecklistTemplates.TaskTemplate("Préparer le poste", -1),
                    new ChecklistTemplates.TaskTemplate("Accueillir l'employé", 0),
                    new ChecklistTemplates.TaskTemplate("Point de fin d'essai", 90)),
            List.of(new ChecklistTemplates.TaskTemplate("Récupérer le badge", 0)));

    private final Employee amina = employee(2L, "amina@example.com", null);

    @Test
    void checklist_shouldDateEachTaskFromTheGivenDay_inTheOrderOfTheConfiguration() {
        List<OnboardingTask> tasks = templates.checklist(amina, TaskType.ONBOARDING, LocalDate.of(2030, 1, 1));

        assertThat(tasks).extracting(OnboardingTask::getSortOrder, OnboardingTask::getLabel, OnboardingTask::getDueDate)
                .containsExactly(
                        tuple(0, "Préparer le poste", LocalDate.of(2029, 12, 31)), // the day before
                        tuple(1, "Accueillir l'employé", LocalDate.of(2030, 1, 1)),
                        tuple(2, "Point de fin d'essai", LocalDate.of(2030, 4, 1)));
        assertThat(tasks).allSatisfy(task -> {
            assertThat(task.getEmployee()).isSameAs(amina);
            assertThat(task.getType()).isEqualTo(TaskType.ONBOARDING);
            assertThat(task.isDone()).isFalse();
        });
    }

    @Test
    void checklist_shouldOnlyTakeTheTasksOfItsType() {
        assertThat(templates.checklist(amina, TaskType.OFFBOARDING, LocalDate.of(2030, 6, 30)))
                .extracting(OnboardingTask::getLabel, OnboardingTask::getDueDate)
                .containsExactly(tuple("Récupérer le badge", LocalDate.of(2030, 6, 30)));
    }

    @Test
    void checklist_shouldBeEmpty_whenTheConfigurationHasNoTask() {
        ChecklistTemplates none = new ChecklistTemplates(List.of(), List.of());

        assertThat(none.checklist(amina, TaskType.ONBOARDING, LocalDate.of(2030, 1, 1))).isEmpty();
    }

    @Test
    void markDone_shouldKeepWhoTickedItFirst_andMarkNotDoneForgetIt() {
        OnboardingTask task = templates.checklist(amina, TaskType.OFFBOARDING, LocalDate.of(2030, 6, 30)).getFirst();
        Instant first = Instant.parse("2030-06-30T10:00:00Z");

        task.markDone("hr@example.com", first);
        task.markDone("manager@example.com", first.plusSeconds(60));

        assertThat(task.isDone()).isTrue();
        assertThat(task.getDoneBy()).isEqualTo("hr@example.com");
        assertThat(task.getDoneAt()).isEqualTo(first);

        task.markNotDone();

        assertThat(task.isDone()).isFalse();
        assertThat(task.getDoneBy()).isNull();
        assertThat(task.getDoneAt()).isNull();
    }
}
