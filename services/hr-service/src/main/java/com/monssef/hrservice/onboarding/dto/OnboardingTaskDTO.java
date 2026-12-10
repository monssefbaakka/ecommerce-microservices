package com.monssef.hrservice.onboarding.dto;

import com.monssef.hrservice.onboarding.TaskType;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDate;

@Schema(description = "Tâche de la checklist d'arrivée ou de départ d'un employé")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OnboardingTaskDTO {

    @Schema(description = "Identifiant", example = "12")
    private Long id;

    @Schema(description = "Identifiant de l'employé", example = "4")
    private Long employeeId;

    @Schema(description = "ONBOARDING (arrivée) ou OFFBOARDING (départ)")
    private TaskType type;

    @Schema(description = "Ce qu'il y a à faire", example = "Récupérer le matériel et le badge")
    private String label;

    @Schema(description = "Échéance, depuis la date d'embauche ou de sortie", example = "2026-12-31")
    private LocalDate dueDate;

    @Schema(description = "Faite ou non", example = "false")
    private boolean done;

    @Schema(description = "Quand elle a été cochée, absent tant qu'elle n'est pas faite")
    private Instant doneAt;

    @Schema(description = "Email du compte qui l'a cochée", example = "hr@example.com")
    private String doneBy;
}
