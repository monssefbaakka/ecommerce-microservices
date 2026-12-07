package com.monssef.hrservice.employee;

import com.monssef.hrservice.auth.CurrentUser;
import com.monssef.hrservice.config.OpenApiConfig;
import com.monssef.hrservice.employee.dto.EmployeeDTO;
import com.monssef.hrservice.employee.dto.EmployeeRequest;
import com.monssef.hrservice.employee.dto.TerminationRequest;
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
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;

@RestController
@RequestMapping("/api/hr/employees")
@RequiredArgsConstructor
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@Tag(name = "Employés", description = "Fiches des employés : sa propre fiche pour tout employé, son équipe pour un "
        + "MANAGER, toutes et l'écriture pour HR_ADMIN")
public class EmployeeController {

    private final EmployeeService service;

    @GetMapping
    @Operation(summary = "Recherche d'employés",
            description = "HR_ADMIN voit tous les employés, un MANAGER seulement ceux qu'il manage directement")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Page d'employés"),
            @ApiResponse(responseCode = "400", description = "Tri inconnu (?sort=foo)", content = @Content),
            @ApiResponse(responseCode = "404", description = "Le MANAGER n'a pas de fiche employé", content = @Content),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content),
            @ApiResponse(responseCode = "403", description = "Réservé aux rôles MANAGER et HR_ADMIN", content = @Content)
    })
    public Page<EmployeeDTO> findAll(
            @Parameter(hidden = true) Authentication authentication,
            @RequestParam(required = false) @Parameter(description = "Filtre par département") Long departmentId,
            @RequestParam(required = false) @Parameter(description = "Filtre par statut") EmployeeStatus status,
            @RequestParam(required = false) @Parameter(description = "Recherche partielle sur le prénom, le nom ou "
                    + "le matricule (insensible à la casse)") String search,
            @ParameterObject @PageableDefault(size = 20, sort = {"lastName", "firstName"}) Pageable pageable) {
        return service.findAll(CurrentUser.from(authentication), departmentId, status, search, pageable);
    }

    @GetMapping("/me")
    @Operation(summary = "Ma fiche", description = "La fiche dont l'email est celui du compte connecté")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Fiche trouvée",
                    content = @Content(schema = @Schema(implementation = EmployeeDTO.class))),
            @ApiResponse(responseCode = "404", description = "Aucune fiche pour ce compte", content = @Content),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content),
            @ApiResponse(responseCode = "403", description = "Réservé aux rôles EMPLOYEE, MANAGER et HR_ADMIN", content = @Content)
    })
    public EmployeeDTO findMe(@Parameter(hidden = true) Authentication authentication) {
        return service.findMe(authentication.getName());
    }

    @GetMapping("/{id}")
    @Operation(summary = "Détail d'une fiche",
            description = "HR_ADMIN lit toutes les fiches, un MANAGER la sienne et celles de son équipe directe")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Fiche trouvée",
                    content = @Content(schema = @Schema(implementation = EmployeeDTO.class))),
            @ApiResponse(responseCode = "404", description = "Employé introuvable, ou hors de l'équipe du MANAGER",
                    content = @Content),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content),
            @ApiResponse(responseCode = "403", description = "Réservé aux rôles MANAGER et HR_ADMIN", content = @Content)
    })
    public EmployeeDTO findById(@Parameter(hidden = true) Authentication authentication,
                                @PathVariable @Parameter(description = "Identifiant de l'employé") Long id) {
        return service.findById(CurrentUser.from(authentication), id);
    }

    @PostMapping
    @Operation(summary = "Créer une fiche employé", description = "L'employé commence ACTIVE")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Fiche créée",
                    content = @Content(schema = @Schema(implementation = EmployeeDTO.class))),
            @ApiResponse(responseCode = "400", description = "Requête invalide", content = @Content),
            @ApiResponse(responseCode = "404", description = "Poste ou manager introuvable", content = @Content),
            @ApiResponse(responseCode = "409", description = "Matricule ou email déjà utilisé, manager sorti",
                    content = @Content),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content),
            @ApiResponse(responseCode = "403", description = "Réservé au rôle HR_ADMIN", content = @Content)
    })
    public ResponseEntity<EmployeeDTO> create(@Valid @RequestBody EmployeeRequest request) {
        EmployeeDTO created = service.create(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.getId())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    @PostMapping("/{id}/termination")
    @Operation(summary = "Sortie d'un employé",
            description = "L'employé passe TERMINATED à la date donnée, et ses contrats en cours se terminent ce "
                    + "jour-là. Refusé tant qu'il manage des employés actifs")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Employé sorti",
                    content = @Content(schema = @Schema(implementation = EmployeeDTO.class))),
            @ApiResponse(responseCode = "400", description = "Requête invalide, ou date avant l'embauche", content = @Content),
            @ApiResponse(responseCode = "404", description = "Employé introuvable", content = @Content),
            @ApiResponse(responseCode = "409", description = "Déjà sorti, manage encore des employés actifs, ou un "
                    + "contrat commence après la date", content = @Content),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content),
            @ApiResponse(responseCode = "403", description = "Réservé au rôle HR_ADMIN", content = @Content)
    })
    public EmployeeDTO terminate(@PathVariable @Parameter(description = "Identifiant de l'employé") Long id,
                                 @Valid @RequestBody TerminationRequest request) {
        return service.terminate(id, request.getTerminationDate());
    }

    @PutMapping("/{id}")
    @Operation(summary = "Modifier une fiche employé", description = "Pas celle d'un employé sorti")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Fiche modifiée",
                    content = @Content(schema = @Schema(implementation = EmployeeDTO.class))),
            @ApiResponse(responseCode = "400", description = "Requête invalide, ou l'employé serait son propre manager",
                    content = @Content),
            @ApiResponse(responseCode = "404", description = "Employé, poste ou manager introuvable", content = @Content),
            @ApiResponse(responseCode = "409", description = "Matricule ou email déjà utilisé, employé ou manager "
                    + "sorti, ou boucle dans la hiérarchie", content = @Content),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content),
            @ApiResponse(responseCode = "403", description = "Réservé au rôle HR_ADMIN", content = @Content)
    })
    public EmployeeDTO update(@PathVariable @Parameter(description = "Identifiant de l'employé") Long id,
                              @Valid @RequestBody EmployeeRequest request) {
        return service.update(id, request);
    }
}
