package com.monssef.hrservice.onboarding;

import com.monssef.hrservice.auth.CurrentUser;
import com.monssef.hrservice.config.OpenApiConfig;
import com.monssef.hrservice.onboarding.dto.OnboardingTaskDTO;
import com.monssef.hrservice.onboarding.dto.OnboardingTaskUpdate;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/hr/employees")
@RequiredArgsConstructor
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@Tag(name = "Onboarding / offboarding", description = "Checklists d'arrivée et de départ, créées d'office à la "
        + "création de la fiche et à la sortie de l'employé, depuis la configuration hr.onboarding")
public class OnboardingTaskController {

    private final OnboardingTaskService service;

    @GetMapping("/me/tasks")
    @Operation(summary = "Mes tâches d'arrivée et de départ", description = "Arrivée d'abord, dans l'ordre de la checklist")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Liste des tâches"),
            @ApiResponse(responseCode = "400", description = "Type inconnu", content = @Content),
            @ApiResponse(responseCode = "404", description = "Aucune fiche pour ce compte", content = @Content),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content),
            @ApiResponse(responseCode = "403", description = "Réservé aux rôles EMPLOYEE, MANAGER et HR_ADMIN", content = @Content)
    })
    public List<OnboardingTaskDTO> findMine(
            @Parameter(hidden = true) Authentication authentication,
            @RequestParam(required = false) @Parameter(description = "Une seule des deux checklists") TaskType type) {
        return service.findMine(authentication.getName(), type);
    }

    @GetMapping("/{id}/tasks")
    @Operation(summary = "Tâches d'arrivée et de départ d'un employé",
            description = "HR_ADMIN pour tout employé, un MANAGER pour lui-même et son équipe directe. Arrivée d'abord, "
                    + "dans l'ordre de la checklist")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Liste des tâches"),
            @ApiResponse(responseCode = "400", description = "Type inconnu", content = @Content),
            @ApiResponse(responseCode = "404", description = "Employé introuvable, ou hors de l'équipe du MANAGER",
                    content = @Content),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content),
            @ApiResponse(responseCode = "403", description = "Réservé aux rôles MANAGER et HR_ADMIN", content = @Content)
    })
    public List<OnboardingTaskDTO> findByEmployee(
            @Parameter(hidden = true) Authentication authentication,
            @PathVariable @Parameter(description = "Identifiant de l'employé") Long id,
            @RequestParam(required = false) @Parameter(description = "Une seule des deux checklists") TaskType type) {
        return service.findByEmployee(CurrentUser.from(authentication), id, type);
    }

    @PatchMapping("/{id}/tasks/{taskId}")
    @Operation(summary = "Cocher ou décocher une tâche",
            description = "HR_ADMIN, ou le manager direct de l'employé. Pas l'employé lui-même")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Tâche modifiée",
                    content = @Content(schema = @Schema(implementation = OnboardingTaskDTO.class))),
            @ApiResponse(responseCode = "400", description = "Requête invalide", content = @Content),
            @ApiResponse(responseCode = "404", description = "Employé ou tâche introuvable, ou employé hors de l'équipe "
                    + "du MANAGER", content = @Content),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content),
            @ApiResponse(responseCode = "403", description = "Réservé à HR_ADMIN et au manager direct de l'employé",
                    content = @Content)
    })
    public OnboardingTaskDTO setDone(@Parameter(hidden = true) Authentication authentication,
                                     @PathVariable @Parameter(description = "Identifiant de l'employé") Long id,
                                     @PathVariable @Parameter(description = "Identifiant de la tâche") Long taskId,
                                     @Valid @RequestBody OnboardingTaskUpdate request) {
        return service.setDone(CurrentUser.from(authentication), id, taskId, request.getDone());
    }
}
