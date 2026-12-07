package com.monssef.hrservice.department;

import com.monssef.hrservice.config.OpenApiConfig;
import com.monssef.hrservice.department.dto.DepartmentDTO;
import com.monssef.hrservice.department.dto.DepartmentRequest;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/api/hr/departments")
@RequiredArgsConstructor
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@Tag(name = "Départements", description = "Organisation de l'entreprise : lecture pour tout employé, écriture HR_ADMIN")
public class DepartmentController {

    private final DepartmentService service;

    @GetMapping
    @Operation(summary = "Liste des départements", description = "Tous les départements, triés par nom")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Liste récupérée"),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content),
            @ApiResponse(responseCode = "403", description = "Réservé aux rôles EMPLOYEE, MANAGER et HR_ADMIN", content = @Content)
    })
    public List<DepartmentDTO> findAll() {
        return service.findAll();
    }

    @GetMapping("/{id}")
    @Operation(summary = "Détail d'un département")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Département trouvé",
                    content = @Content(schema = @Schema(implementation = DepartmentDTO.class))),
            @ApiResponse(responseCode = "404", description = "Département introuvable", content = @Content),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content),
            @ApiResponse(responseCode = "403", description = "Réservé aux rôles EMPLOYEE, MANAGER et HR_ADMIN", content = @Content)
    })
    public DepartmentDTO findById(@PathVariable @Parameter(description = "Identifiant du département") Long id) {
        return service.findById(id);
    }

    @PostMapping
    @Operation(summary = "Créer un département")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Département créé",
                    content = @Content(schema = @Schema(implementation = DepartmentDTO.class))),
            @ApiResponse(responseCode = "400", description = "Requête invalide", content = @Content),
            @ApiResponse(responseCode = "409", description = "Code ou nom déjà utilisé", content = @Content),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content),
            @ApiResponse(responseCode = "403", description = "Réservé au rôle HR_ADMIN", content = @Content)
    })
    public ResponseEntity<DepartmentDTO> create(@Valid @RequestBody DepartmentRequest request) {
        DepartmentDTO created = service.create(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.getId())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Modifier un département")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Département modifié",
                    content = @Content(schema = @Schema(implementation = DepartmentDTO.class))),
            @ApiResponse(responseCode = "400", description = "Requête invalide", content = @Content),
            @ApiResponse(responseCode = "404", description = "Département introuvable", content = @Content),
            @ApiResponse(responseCode = "409", description = "Code ou nom déjà utilisé", content = @Content),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content),
            @ApiResponse(responseCode = "403", description = "Réservé au rôle HR_ADMIN", content = @Content)
    })
    public DepartmentDTO update(@PathVariable @Parameter(description = "Identifiant du département") Long id,
                                @Valid @RequestBody DepartmentRequest request) {
        return service.update(id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Supprimer un département", description = "Seulement s'il n'a plus aucun poste")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Département supprimé", content = @Content),
            @ApiResponse(responseCode = "404", description = "Département introuvable", content = @Content),
            @ApiResponse(responseCode = "409", description = "Le département a encore des postes", content = @Content),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content),
            @ApiResponse(responseCode = "403", description = "Réservé au rôle HR_ADMIN", content = @Content)
    })
    public void delete(@PathVariable @Parameter(description = "Identifiant du département") Long id) {
        service.delete(id);
    }
}
