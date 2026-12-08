package com.monssef.hrservice.leave;

import com.monssef.hrservice.config.OpenApiConfig;
import com.monssef.hrservice.leave.dto.LeaveTypeDTO;
import com.monssef.hrservice.leave.dto.LeaveTypeRequest;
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
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/api/hr/leave-types")
@RequiredArgsConstructor
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@Tag(name = "Types de congé", description = "Lecture pour tout employé, écriture HR_ADMIN. Jamais supprimés")
public class LeaveTypeController {

    private final LeaveTypeService service;

    @GetMapping
    @Operation(summary = "Liste des types de congé", description = "Triés par nom")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Liste récupérée"),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content),
            @ApiResponse(responseCode = "403", description = "Réservé aux rôles EMPLOYEE, MANAGER et HR_ADMIN", content = @Content)
    })
    public List<LeaveTypeDTO> findAll() {
        return service.findAll();
    }

    @GetMapping("/{id}")
    @Operation(summary = "Détail d'un type de congé")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Type trouvé",
                    content = @Content(schema = @Schema(implementation = LeaveTypeDTO.class))),
            @ApiResponse(responseCode = "404", description = "Type introuvable", content = @Content),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content),
            @ApiResponse(responseCode = "403", description = "Réservé aux rôles EMPLOYEE, MANAGER et HR_ADMIN", content = @Content)
    })
    public LeaveTypeDTO findById(@PathVariable @Parameter(description = "Identifiant du type") Long id) {
        return service.findById(id);
    }

    @PostMapping
    @Operation(summary = "Créer un type de congé")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Type créé",
                    content = @Content(schema = @Schema(implementation = LeaveTypeDTO.class))),
            @ApiResponse(responseCode = "400", description = "Requête invalide", content = @Content),
            @ApiResponse(responseCode = "409", description = "Code ou nom déjà utilisé", content = @Content),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content),
            @ApiResponse(responseCode = "403", description = "Réservé au rôle HR_ADMIN", content = @Content)
    })
    public ResponseEntity<LeaveTypeDTO> create(@Valid @RequestBody LeaveTypeRequest request) {
        LeaveTypeDTO created = service.create(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.getId())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Modifier un type de congé",
            description = "Un nouveau nombre de jours par an vaut pour les soldes ouverts ensuite, pas pour ceux déjà ouverts")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Type modifié",
                    content = @Content(schema = @Schema(implementation = LeaveTypeDTO.class))),
            @ApiResponse(responseCode = "400", description = "Requête invalide", content = @Content),
            @ApiResponse(responseCode = "404", description = "Type introuvable", content = @Content),
            @ApiResponse(responseCode = "409", description = "Code ou nom déjà utilisé", content = @Content),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content),
            @ApiResponse(responseCode = "403", description = "Réservé au rôle HR_ADMIN", content = @Content)
    })
    public LeaveTypeDTO update(@PathVariable @Parameter(description = "Identifiant du type") Long id,
                               @Valid @RequestBody LeaveTypeRequest request) {
        return service.update(id, request);
    }
}
