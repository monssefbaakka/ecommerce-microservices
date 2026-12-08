package com.monssef.hrservice.leave;

import com.monssef.hrservice.auth.CurrentUser;
import com.monssef.hrservice.config.OpenApiConfig;
import com.monssef.hrservice.leave.dto.LeaveRequestCreate;
import com.monssef.hrservice.leave.dto.LeaveRequestDTO;
import com.monssef.hrservice.leave.dto.LeaveReviewRequest;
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
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;

@RestController
@RequestMapping("/api/hr")
@RequiredArgsConstructor
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@Tag(name = "Demandes de congé", description = "Chaque employé demande ses congés ; son manager direct ou HR_ADMIN "
        + "les valide ou les refuse")
public class LeaveRequestController {

    private final LeaveRequestService service;

    @PostMapping("/leave-requests")
    @Operation(summary = "Demander un congé",
            description = "Pour l'employé connecté. Seuls les jours ouvrés sont décomptés (ni week-end ni jour férié). "
                    + "Refusée si elle chevauche une autre demande en attente ou approuvée, ou dépasse le solde")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Demande créée, en attente (PENDING)",
                    content = @Content(schema = @Schema(implementation = LeaveRequestDTO.class))),
            @ApiResponse(responseCode = "400", description = "Requête invalide, fin avant le début, début avant "
                    + "l'embauche, ou aucun jour ouvré", content = @Content),
            @ApiResponse(responseCode = "404", description = "Type de congé introuvable, ou aucune fiche pour ce compte",
                    content = @Content),
            @ApiResponse(responseCode = "409", description = "Chevauche une autre demande, solde insuffisant, ou "
                    + "employé sorti", content = @Content),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content),
            @ApiResponse(responseCode = "403", description = "Réservé aux rôles EMPLOYEE, MANAGER et HR_ADMIN", content = @Content)
    })
    public ResponseEntity<LeaveRequestDTO> create(@Parameter(hidden = true) Authentication authentication,
                                                  @Valid @RequestBody LeaveRequestCreate request) {
        LeaveRequestDTO created = service.create(authentication.getName(), request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.getId())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    @GetMapping("/employees/me/leave-requests")
    @Operation(summary = "Mes demandes de congé", description = "Les plus récentes d'abord")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Page de demandes"),
            @ApiResponse(responseCode = "400", description = "Tri inconnu", content = @Content),
            @ApiResponse(responseCode = "404", description = "Aucune fiche pour ce compte", content = @Content),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content),
            @ApiResponse(responseCode = "403", description = "Réservé aux rôles EMPLOYEE, MANAGER et HR_ADMIN", content = @Content)
    })
    public Page<LeaveRequestDTO> findMine(
            @Parameter(hidden = true) Authentication authentication,
            @RequestParam(required = false) @Parameter(description = "Filtre par statut") LeaveRequestStatus status,
            @ParameterObject @PageableDefault(size = 20, sort = "startDate", direction = Sort.Direction.DESC)
            Pageable pageable) {
        return service.findMine(authentication.getName(), status, pageable);
    }

    @GetMapping("/leave-requests")
    @Operation(summary = "Demandes à traiter",
            description = "HR_ADMIN voit toutes les demandes, un MANAGER celles des employés qu'il manage "
                    + "directement. ?status=PENDING : celles qui attendent une décision")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Page de demandes"),
            @ApiResponse(responseCode = "400", description = "Tri inconnu", content = @Content),
            @ApiResponse(responseCode = "404", description = "Le MANAGER n'a pas de fiche employé", content = @Content),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content),
            @ApiResponse(responseCode = "403", description = "Réservé aux rôles MANAGER et HR_ADMIN", content = @Content)
    })
    public Page<LeaveRequestDTO> findAll(
            @Parameter(hidden = true) Authentication authentication,
            @RequestParam(required = false) @Parameter(description = "Filtre par employé") Long employeeId,
            @RequestParam(required = false) @Parameter(description = "Filtre par statut") LeaveRequestStatus status,
            @ParameterObject @PageableDefault(size = 20, sort = "startDate") Pageable pageable) {
        return service.findAll(CurrentUser.from(authentication), employeeId, status, pageable);
    }

    @GetMapping("/leave-requests/{id}")
    @Operation(summary = "Détail d'une demande",
            description = "Pour l'employé qui l'a faite, son manager direct et HR_ADMIN")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Demande trouvée",
                    content = @Content(schema = @Schema(implementation = LeaveRequestDTO.class))),
            @ApiResponse(responseCode = "404", description = "Demande introuvable, ou d'un autre employé", content = @Content),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content),
            @ApiResponse(responseCode = "403", description = "Réservé aux rôles EMPLOYEE, MANAGER et HR_ADMIN", content = @Content)
    })
    public LeaveRequestDTO findById(@Parameter(hidden = true) Authentication authentication,
                                    @PathVariable @Parameter(description = "Identifiant de la demande") Long id) {
        return service.findById(CurrentUser.from(authentication), id);
    }

    @PostMapping("/leave-requests/{id}/approve")
    @Operation(summary = "Valider une demande",
            description = "Par le manager direct de l'employé ou HR_ADMIN. Les jours sont décomptés du solde et "
                    + "l'événement leave.approved est publié")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Demande approuvée",
                    content = @Content(schema = @Schema(implementation = LeaveRequestDTO.class))),
            @ApiResponse(responseCode = "400", description = "Requête invalide", content = @Content),
            @ApiResponse(responseCode = "403", description = "Sa propre demande, ou rôle non RH", content = @Content),
            @ApiResponse(responseCode = "404", description = "Demande introuvable, ou d'un employé que l'appelant ne "
                    + "manage pas", content = @Content),
            @ApiResponse(responseCode = "409", description = "Demande déjà traitée, ou solde devenu insuffisant",
                    content = @Content),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content)
    })
    public LeaveRequestDTO approve(@Parameter(hidden = true) Authentication authentication,
                                   @PathVariable @Parameter(description = "Identifiant de la demande") Long id,
                                   @Valid @RequestBody(required = false) LeaveReviewRequest request) {
        return service.approve(CurrentUser.from(authentication), id, request == null ? null : request.getComment());
    }

    @PostMapping("/leave-requests/{id}/reject")
    @Operation(summary = "Refuser une demande",
            description = "Par le manager direct de l'employé ou HR_ADMIN, avec un commentaire")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Demande refusée",
                    content = @Content(schema = @Schema(implementation = LeaveRequestDTO.class))),
            @ApiResponse(responseCode = "400", description = "Requête invalide, ou commentaire absent", content = @Content),
            @ApiResponse(responseCode = "403", description = "Sa propre demande, ou rôle non RH", content = @Content),
            @ApiResponse(responseCode = "404", description = "Demande introuvable, ou d'un employé que l'appelant ne "
                    + "manage pas", content = @Content),
            @ApiResponse(responseCode = "409", description = "Demande déjà traitée", content = @Content),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content)
    })
    public LeaveRequestDTO reject(@Parameter(hidden = true) Authentication authentication,
                                  @PathVariable @Parameter(description = "Identifiant de la demande") Long id,
                                  @Valid @RequestBody LeaveReviewRequest request) {
        return service.reject(CurrentUser.from(authentication), id, request.getComment());
    }

    @PostMapping("/leave-requests/{id}/cancel")
    @Operation(summary = "Annuler une demande",
            description = "Par l'employé qui l'a faite ou HR_ADMIN : en attente à tout moment, approuvée avant son "
                    + "premier jour (ses jours reviennent au solde)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Demande annulée",
                    content = @Content(schema = @Schema(implementation = LeaveRequestDTO.class))),
            @ApiResponse(responseCode = "403", description = "Manager de l'employé, ou rôle non RH", content = @Content),
            @ApiResponse(responseCode = "404", description = "Demande introuvable, ou d'un autre employé", content = @Content),
            @ApiResponse(responseCode = "409", description = "Déjà refusée ou annulée, ou congé déjà commencé",
                    content = @Content),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content)
    })
    public LeaveRequestDTO cancel(@Parameter(hidden = true) Authentication authentication,
                                  @PathVariable @Parameter(description = "Identifiant de la demande") Long id) {
        return service.cancel(CurrentUser.from(authentication), id);
    }
}
