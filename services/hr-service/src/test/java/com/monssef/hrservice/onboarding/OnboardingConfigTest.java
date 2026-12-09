package com.monssef.hrservice.onboarding;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

// hr.onboarding read into the ChecklistTemplates, the way application.yml writes it
class OnboardingConfigTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(OnboardingConfig.class);

    @Test
    void shouldReadBothChecklists_inTheirOrder() {
        runner.withPropertyValues(
                "hr.onboarding.onboarding[0].label=  Préparer le poste  ",
                "hr.onboarding.onboarding[0].due-in-days=-1",
                "hr.onboarding.onboarding[1].label=Accueillir l'employé",
                "hr.onboarding.onboarding[1].due-in-days=0",
                "hr.onboarding.offboarding[0].label=Récupérer le badge",
                "hr.onboarding.offboarding[0].due-in-days=0"
        ).run(context -> {
            ChecklistTemplates templates = context.getBean(ChecklistTemplates.class);
            assertThat(templates.of(TaskType.ONBOARDING)).containsExactly(
                    new ChecklistTemplates.TaskTemplate("Préparer le poste", -1),
                    new ChecklistTemplates.TaskTemplate("Accueillir l'employé", 0));
            assertThat(templates.of(TaskType.OFFBOARDING)).hasSize(1);
        });
    }

    @Test
    void shouldAcceptAnEmptyChecklist() {
        runner.withPropertyValues(
                "hr.onboarding.onboarding[0].label=Accueillir l'employé",
                "hr.onboarding.onboarding[0].due-in-days=0",
                "hr.onboarding.offboarding="
        ).run(context -> assertThat(context.getBean(ChecklistTemplates.class).of(TaskType.OFFBOARDING)).isEmpty());
    }

    @Test
    void shouldStopTheStartup_withoutTheChecklists() {
        runner.run(context -> assertThat(context).hasFailed()
                .getFailure().hasStackTraceContaining("Missing hr.onboarding.onboarding"));
    }

    @Test
    void shouldStopTheStartup_onATaskWithoutLabel() {
        runner.withPropertyValues(
                "hr.onboarding.onboarding[0].label= ",
                "hr.onboarding.onboarding[0].due-in-days=0",
                "hr.onboarding.offboarding="
        ).run(context -> assertThat(context).hasFailed()
                .getFailure().hasStackTraceContaining("A task of hr.onboarding.onboarding has no label"));
    }

    @Test
    void shouldStopTheStartup_onATaskWithoutDueDate() {
        runner.withPropertyValues(
                "hr.onboarding.onboarding=",
                "hr.onboarding.offboarding[0].label=Récupérer le badge"
        ).run(context -> assertThat(context).hasFailed()
                .getFailure().hasStackTraceContaining(
                        "The task \"Récupérer le badge\" of hr.onboarding.offboarding has no due-in-days"));
    }

    @Test
    void shouldStopTheStartup_onALabelLongerThanItsColumn() {
        runner.withPropertyValues(
                "hr.onboarding.onboarding[0].label=" + "x".repeat(201),
                "hr.onboarding.onboarding[0].due-in-days=0",
                "hr.onboarding.offboarding="
        ).run(context -> assertThat(context).hasFailed()
                .getFailure().hasStackTraceContaining("is over 200 characters"));
    }
}
