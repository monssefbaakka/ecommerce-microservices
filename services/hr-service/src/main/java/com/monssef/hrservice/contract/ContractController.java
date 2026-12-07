package com.monssef.hrservice.contract;

import com.monssef.hrservice.config.OpenApiConfig;
import com.monssef.hrservice.contract.dto.ContractDTO;
import com.monssef.hrservice.contract.dto.ContractEndRequest;
import com.monssef.hrservice.contract.dto.ContractRequest;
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
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;

// Salaries: HR_ADMIN reads and writes every contract, an employee only reads their own (/me)
@RestController
@RequestMapping("/api/hr")
@RequiredArgsConstructor
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@Tag(name = "Contrats", description = "Contrats de travail : les siens pour tout employé, tous pour HR_ADMIN")
public class ContractController {

    private final ContractService service;

    @GetMapping("/employees/me/contracts")
    @Operation(summary = "Mes contrats", description = "Du plus récent au plus ancien")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Contrats de l'employé connecté"),
            @ApiResponse(responseCode = "404", description = "Aucune fiche pour ce compte", content = @Content),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content),
            @ApiResponse(responseCode = "403", description = "Réservé aux rôles EMPLOYEE, MANAGER et HR_ADMIN", content = @Content)
    })
    public List<ContractDTO> findMine(@Parameter(hidden = true) Authentication authentication) {
        return service.findMine(authentication.getName());
    }

    @GetMapping("/employees/{employeeId}/contracts")
    @Operation(summary = "Contrats d'un employé", description = "Du plus récent au plus ancien")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Contrats de l'employé"),
            @ApiResponse(responseCode = "404", description = "Employé introuvable", content = @Content),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content),
            @ApiResponse(responseCode = "403", description = "Réservé au rôle HR_ADMIN", content = @Content)
    })
    public List<ContractDTO> findByEmployee(
            @PathVariable @Parameter(description = "Identifiant de l'employé") Long employeeId) {
        return service.findByEmployee(employeeId);
    }

    @PostMapping("/employees/{employeeId}/contracts")
    @Operation(summary = "Ajouter un contrat",
            description = "Un CDI sans date de fin, les autres types avec. Jamais avant l'embauche, jamais en même "
                    + "temps qu'un autre contrat de l'employé")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Contrat créé",
                    content = @Content(schema = @Schema(implementation = ContractDTO.class))),
            @ApiResponse(responseCode = "400", description = "Requête invalide ou dates incohérentes", content = @Content),
            @ApiResponse(responseCode = "404", description = "Employé introuvable", content = @Content),
            @ApiResponse(responseCode = "409", description = "Chevauche un autre contrat, ou employé sorti", content = @Content),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content),
            @ApiResponse(responseCode = "403", description = "Réservé au rôle HR_ADMIN", content = @Content)
    })
    public ResponseEntity<ContractDTO> create(
            @PathVariable @Parameter(description = "Identifiant de l'employé") Long employeeId,
            @Valid @RequestBody ContractRequest request) {
        ContractDTO created = service.create(employeeId, request);
        URI location = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/hr/contracts/{id}")
                .buildAndExpand(created.getId())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    @GetMapping("/contracts/{id}")
    @Operation(summary = "Détail d'un contrat")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Contrat trouvé",
                    content = @Content(schema = @Schema(implementation = ContractDTO.class))),
            @ApiResponse(responseCode = "404", description = "Contrat introuvable", content = @Content),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content),
            @ApiResponse(responseCode = "403", description = "Réservé au rôle HR_ADMIN", content = @Content)
    })
    public ContractDTO findById(@PathVariable @Parameter(description = "Identifiant du contrat") Long id) {
        return service.findById(id);
    }

    @PostMapping("/contracts/{id}/end")
    @Operation(summary = "Terminer un contrat",
            description = "Fixe le dernier jour d'un CDI, ou avance celui d'un autre contrat. Jamais plus tard que prévu")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Contrat terminé",
                    content = @Content(schema = @Schema(implementation = ContractDTO.class))),
            @ApiResponse(responseCode = "400", description = "Requête invalide, ou fin avant le début", content = @Content),
            @ApiResponse(responseCode = "404", description = "Contrat introuvable", content = @Content),
            @ApiResponse(responseCode = "409", description = "Date après la fin déjà prévue", content = @Content),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content),
            @ApiResponse(responseCode = "403", description = "Réservé au rôle HR_ADMIN", content = @Content)
    })
    public ContractDTO end(@PathVariable @Parameter(description = "Identifiant du contrat") Long id,
                           @Valid @RequestBody ContractEndRequest request) {
        return service.end(id, request.getEndDate());
    }
}
