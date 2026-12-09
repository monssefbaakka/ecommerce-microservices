package com.monssef.hrservice.onboarding;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * The checklists of hr.onboarding in application.yml. No default: a missing list, a task without a label or a due
 * date stop the startup rather than give employees a checklist nobody wrote. An empty list ([]) is a choice: no
 * checklist of that type.
 */
@Configuration
@EnableConfigurationProperties(OnboardingConfig.OnboardingProperties.class)
public class OnboardingConfig {

    // The size of onboarding_tasks.label (V12)
    static final int MAX_LABEL_LENGTH = 200;

    @Bean
    public ChecklistTemplates checklistTemplates(OnboardingProperties properties) {
        return new ChecklistTemplates(templates(properties.onboarding(), "onboarding"),
                templates(properties.offboarding(), "offboarding"));
    }

    private static List<ChecklistTemplates.TaskTemplate> templates(List<Task> tasks, String name) {
        if (tasks == null) {
            throw new IllegalStateException("Missing hr.onboarding." + name);
        }
        return tasks.stream().map(task -> {
            if (task.label() == null || task.label().isBlank()) {
                throw new IllegalStateException("A task of hr.onboarding.%s has no label".formatted(name));
            }
            String label = task.label().trim();
            if (label.length() > MAX_LABEL_LENGTH) {
                throw new IllegalStateException("The label of a task of hr.onboarding.%s is over %d characters: %s"
                        .formatted(name, MAX_LABEL_LENGTH, label));
            }
            if (task.dueInDays() == null) {
                throw new IllegalStateException("The task \"%s\" of hr.onboarding.%s has no due-in-days"
                        .formatted(label, name));
            }
            return new ChecklistTemplates.TaskTemplate(label, task.dueInDays());
        }).toList();
    }

    @ConfigurationProperties("hr.onboarding")
    public record OnboardingProperties(List<Task> onboarding, List<Task> offboarding) {
    }

    public record Task(String label, Integer dueInDays) {
    }
}
