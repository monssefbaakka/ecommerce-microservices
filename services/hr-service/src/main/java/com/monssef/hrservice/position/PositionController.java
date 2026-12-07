package com.monssef.hrservice.position;

import com.monssef.hrservice.config.OpenApiConfig;
import com.monssef.hrservice.position.dto.PositionDTO;
import com.monssef.hrservice.position.dto.PositionRequest;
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
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/api/hr/positions")
@RequiredArgsConstructor
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@Tag(name = "Postes", description = "Postes des départements : lecture pour tout employé, écriture HR_ADMIN")
public class PositionController {

    private final PositionService service;

    @GetMapping
    @Operation(summary = "Liste des postes", description = "Triés par intitulé, filtrables par département")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Liste récupérée"),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content),
            @ApiResponse(responseCode = "403", description = "Réservé aux rôles EMPLOYEE, MANAGER et HR_ADMIN", content = @Content)
    })
    public List<PositionDTO> findAll(
            @RequestParam(required = false) @Parameter(description = "Filtre par identifiant de département") Long departmentId) {
        return service.findAll(departmentId);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Détail d'un poste")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Poste trouvé",
                    content = @Content(schema = @Schema(implementation = PositionDTO.class))),
            @ApiResponse(responseCode = "404", description = "Poste introuvable", content = @Content),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content),
            @ApiResponse(responseCode = "403", description = "Réservé aux rôles EMPLOYEE, MANAGER et HR_ADMIN", content = @Content)
    })
    public PositionDTO findById(@PathVariable @Parameter(description = "Identifiant du poste") Long id) {
        return service.findById(id);
    }

    @PostMapping
    @Operation(summary = "Créer un poste")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Poste créé",
                    content = @Content(schema = @Schema(implementation = PositionDTO.class))),
            @ApiResponse(responseCode = "400", description = "Requête invalide", content = @Content),
            @ApiResponse(responseCode = "404", description = "Département introuvable", content = @Content),
            @ApiResponse(responseCode = "409", description = "Intitulé déjà utilisé dans ce département", content = @Content),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content),
            @ApiResponse(responseCode = "403", description = "Réservé au rôle HR_ADMIN", content = @Content)
    })
    public ResponseEntity<PositionDTO> create(@Valid @RequestBody PositionRequest request) {
        PositionDTO created = service.create(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.getId())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Modifier un poste", description = "Changer de département y déplace les employés qui l'occupent")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Poste modifié",
                    content = @Content(schema = @Schema(implementation = PositionDTO.class))),
            @ApiResponse(responseCode = "400", description = "Requête invalide", content = @Content),
            @ApiResponse(responseCode = "404", description = "Poste ou département introuvable", content = @Content),
            @ApiResponse(responseCode = "409", description = "Intitulé déjà utilisé dans ce département", content = @Content),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content),
            @ApiResponse(responseCode = "403", description = "Réservé au rôle HR_ADMIN", content = @Content)
    })
    public PositionDTO update(@PathVariable @Parameter(description = "Identifiant du poste") Long id,
                              @Valid @RequestBody PositionRequest request) {
        return service.update(id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Supprimer un poste", description = "Seulement si aucun employé ne l'occupe, même sorti")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Poste supprimé", content = @Content),
            @ApiResponse(responseCode = "404", description = "Poste introuvable", content = @Content),
            @ApiResponse(responseCode = "409", description = "Le poste est occupé par des employés", content = @Content),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content),
            @ApiResponse(responseCode = "403", description = "Réservé au rôle HR_ADMIN", content = @Content)
    })
    public void delete(@PathVariable @Parameter(description = "Identifiant du poste") Long id) {
        service.delete(id);
    }
}
