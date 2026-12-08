package com.monssef.hrservice.leave;

import com.monssef.hrservice.auth.CurrentUser;
import com.monssef.hrservice.config.OpenApiConfig;
import com.monssef.hrservice.leave.dto.LeaveBalanceDTO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/hr/employees")
@RequiredArgsConstructor
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@Tag(name = "Soldes de congé", description = "Par type ayant un nombre de jours par an : acquis, pris, en attente, "
        + "disponibles")
public class LeaveBalanceController {

    private final LeaveBalanceService service;

    @GetMapping("/me/leave-balances")
    @Operation(summary = "Mes soldes de congé", description = "Pour l'année demandée, l'année en cours par défaut")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Un solde par type décompté"),
            @ApiResponse(responseCode = "404", description = "Aucune fiche pour ce compte", content = @Content),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content),
            @ApiResponse(responseCode = "403", description = "Réservé aux rôles EMPLOYEE, MANAGER et HR_ADMIN", content = @Content)
    })
    public List<LeaveBalanceDTO> findMine(@Parameter(hidden = true) Authentication authentication,
                                          @RequestParam(required = false) @Parameter(description = "Année civile")
                                          Integer year) {
        return service.findMine(authentication.getName(), year);
    }

    @GetMapping("/{id}/leave-balances")
    @Operation(summary = "Soldes de congé d'un employé",
            description = "HR_ADMIN pour tous, un MANAGER pour lui-même et son équipe directe")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Un solde par type décompté"),
            @ApiResponse(responseCode = "404", description = "Employé introuvable, ou hors de l'équipe du MANAGER",
                    content = @Content),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content),
            @ApiResponse(responseCode = "403", description = "Réservé aux rôles MANAGER et HR_ADMIN", content = @Content)
    })
    public List<LeaveBalanceDTO> findByEmployee(@Parameter(hidden = true) Authentication authentication,
                                                @PathVariable @Parameter(description = "Identifiant de l'employé") Long id,
                                                @RequestParam(required = false) @Parameter(description = "Année civile")
                                                Integer year) {
        return service.findByEmployee(CurrentUser.from(authentication), id, year);
    }
}
