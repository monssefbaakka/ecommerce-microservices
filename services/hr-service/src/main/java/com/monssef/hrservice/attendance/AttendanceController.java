package com.monssef.hrservice.attendance;

import com.monssef.hrservice.attendance.dto.AttendanceDayDTO;
import com.monssef.hrservice.attendance.dto.AttendanceSummaryDTO;
import com.monssef.hrservice.attendance.dto.AvailabilityDTO;
import com.monssef.hrservice.auth.CurrentUser;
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
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

@RestController
@RequestMapping("/api/hr")
@RequiredArgsConstructor
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@Tag(name = "Pointage", description = "Arrivées et départs des employés, leur historique, leur résumé du mois et "
        + "leur disponibilité")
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

    @GetMapping("/employees/me/attendance")
    @Operation(summary = "Mon historique de pointage",
            description = "Un jour par ligne, du plus ancien au plus récent : jours pointés (PRESENT, LATE), jours "
                    + "ouvrés de congé approuvé (ON_LEAVE) et jours ouvrés passés sans pointage (ABSENT). Du 1er du "
                    + "mois à aujourd'hui par défaut, 366 jours au plus")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Les jours de la période"),
            @ApiResponse(responseCode = "400", description = "Date invalide, fin avant le début, ou plus de 366 jours",
                    content = @Content),
            @ApiResponse(responseCode = "404", description = "Aucune fiche pour ce compte", content = @Content),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content),
            @ApiResponse(responseCode = "403", description = "Réservé aux rôles EMPLOYEE, MANAGER et HR_ADMIN", content = @Content)
    })
    public List<AttendanceDayDTO> findMine(
            @Parameter(hidden = true) Authentication authentication,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            @Parameter(description = "Premier jour, inclus", example = "2026-12-01") LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            @Parameter(description = "Dernier jour, inclus", example = "2026-12-31") LocalDate to) {
        return service.findMine(authentication.getName(), from, to);
    }

    @GetMapping("/employees/{id}/attendance")
    @Operation(summary = "Historique de pointage d'un employé",
            description = "HR_ADMIN pour tous, un MANAGER pour lui-même et son équipe directe")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Les jours de la période"),
            @ApiResponse(responseCode = "400", description = "Date invalide, fin avant le début, ou plus de 366 jours",
                    content = @Content),
            @ApiResponse(responseCode = "404", description = "Employé introuvable, ou hors de l'équipe du MANAGER",
                    content = @Content),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content),
            @ApiResponse(responseCode = "403", description = "Réservé aux rôles MANAGER et HR_ADMIN", content = @Content)
    })
    public List<AttendanceDayDTO> findByEmployee(
            @Parameter(hidden = true) Authentication authentication,
            @PathVariable @Parameter(description = "Identifiant de l'employé") Long id,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            @Parameter(description = "Premier jour, inclus", example = "2026-12-01") LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            @Parameter(description = "Dernier jour, inclus", example = "2026-12-31") LocalDate to) {
        return service.findByEmployee(CurrentUser.from(authentication), id, from, to);
    }

    @GetMapping("/employees/me/attendance/summary")
    @Operation(summary = "Mon résumé du mois",
            description = "Jours ouvrés, présences, retards, absences, congés, minutes travaillées et "
                    + "supplémentaires. Le mois en cours par défaut, compté jusqu'à aujourd'hui")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Résumé du mois",
                    content = @Content(schema = @Schema(implementation = AttendanceSummaryDTO.class))),
            @ApiResponse(responseCode = "400", description = "Mois invalide (yyyy-MM)", content = @Content),
            @ApiResponse(responseCode = "404", description = "Aucune fiche pour ce compte", content = @Content),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content),
            @ApiResponse(responseCode = "403", description = "Réservé aux rôles EMPLOYEE, MANAGER et HR_ADMIN", content = @Content)
    })
    public AttendanceSummaryDTO summarizeMine(
            @Parameter(hidden = true) Authentication authentication,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM")
            @Parameter(description = "Mois (yyyy-MM)", example = "2026-12") YearMonth month) {
        return service.summarizeMine(authentication.getName(), month);
    }

    @GetMapping("/employees/{id}/attendance/summary")
    @Operation(summary = "Résumé du mois d'un employé",
            description = "HR_ADMIN pour tous, un MANAGER pour lui-même et son équipe directe")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Résumé du mois",
                    content = @Content(schema = @Schema(implementation = AttendanceSummaryDTO.class))),
            @ApiResponse(responseCode = "400", description = "Mois invalide (yyyy-MM)", content = @Content),
            @ApiResponse(responseCode = "404", description = "Employé introuvable, ou hors de l'équipe du MANAGER",
                    content = @Content),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content),
            @ApiResponse(responseCode = "403", description = "Réservé aux rôles MANAGER et HR_ADMIN", content = @Content)
    })
    public AttendanceSummaryDTO summarizeByEmployee(
            @Parameter(hidden = true) Authentication authentication,
            @PathVariable @Parameter(description = "Identifiant de l'employé") Long id,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM")
            @Parameter(description = "Mois (yyyy-MM)", example = "2026-12") YearMonth month) {
        return service.summarizeByEmployee(CurrentUser.from(authentication), id, month);
    }

    @GetMapping("/employees/{id}/availability")
    @Operation(summary = "Disponibilité d'un employé",
            description = "Disponible s'il a pointé ce jour-là, et n'est pas reparti pour aujourd'hui : présent et pas "
                    + "en congé. Aujourd'hui par défaut ; connue jusqu'à aujourd'hui seulement. HR_ADMIN pour tous, un "
                    + "MANAGER pour lui-même et son équipe directe")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Disponibilité et sa raison",
                    content = @Content(schema = @Schema(implementation = AvailabilityDTO.class))),
            @ApiResponse(responseCode = "400", description = "Date invalide, ou dans le futur", content = @Content),
            @ApiResponse(responseCode = "404", description = "Employé introuvable, ou hors de l'équipe du MANAGER",
                    content = @Content),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content),
            @ApiResponse(responseCode = "403", description = "Réservé aux rôles MANAGER et HR_ADMIN", content = @Content)
    })
    public AvailabilityDTO availability(
            @Parameter(hidden = true) Authentication authentication,
            @PathVariable @Parameter(description = "Identifiant de l'employé") Long id,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            @Parameter(description = "Jour, aujourd'hui par défaut", example = "2026-12-08") LocalDate date) {
        return service.availability(CurrentUser.from(authentication), id, date);
    }
}
