package com.monssef.hrservice.attendance;

import com.monssef.hrservice.attendance.dto.AttendanceDayDTO;
import com.monssef.hrservice.config.OpenApiConfig;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/hr")
@RequiredArgsConstructor
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@Tag(name = "Pointage", description = "Arrivées et départs des employés, leur historique et leur résumé du mois")
public class AttendanceController {

    private final AttendanceService service;

    @PostMapping("/attendance/check-in")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Pointer mon arrivée",
            description = "Une fois par jour, jamais un jour de congé approuvé. En retard (LATE) après l'heure de "
                    + "début plus la tolérance, un jour ouvré")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Arrivée enregistrée, PRESENT ou LATE",
                    content = @Content(schema = @Schema(implementation = AttendanceDayDTO.class))),
            @ApiResponse(responseCode = "404", description = "Aucune fiche pour ce compte", content = @Content),
            @ApiResponse(responseCode = "409", description = "Déjà pointé aujourd'hui, en congé, pas encore embauché "
                    + "ou sorti", content = @Content),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content),
            @ApiResponse(responseCode = "403", description = "Réservé aux rôles EMPLOYEE, MANAGER et HR_ADMIN", content = @Content)
    })
    public AttendanceDayDTO checkIn(@Parameter(hidden = true) Authentication authentication) {
        return service.checkIn(authentication.getName());
    }

    @PostMapping("/attendance/check-out")
    @Operation(summary = "Pointer mon départ",
            description = "Clôt l'arrivée du jour : temps travaillé (pause déduite) et heures supplémentaires")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Départ enregistré",
                    content = @Content(schema = @Schema(implementation = AttendanceDayDTO.class))),
            @ApiResponse(responseCode = "404", description = "Aucune fiche pour ce compte", content = @Content),
            @ApiResponse(responseCode = "409", description = "Pas d'arrivée aujourd'hui, départ déjà pointé, ou "
                    + "employé sorti", content = @Content),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content),
            @ApiResponse(responseCode = "403", description = "Réservé aux rôles EMPLOYEE, MANAGER et HR_ADMIN", content = @Content)
    })
    public AttendanceDayDTO checkOut(@Parameter(hidden = true) Authentication authentication) {
        return service.checkOut(authentication.getName());
    }
}
