package com.monssef.hrservice.payroll;

import com.monssef.hrservice.auth.CurrentUser;
import com.monssef.hrservice.config.OpenApiConfig;
import com.monssef.hrservice.payroll.dto.PayslipDTO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.util.List;

@RestController
@RequestMapping("/api/hr")
@RequiredArgsConstructor
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@Tag(name = "Paie", description = "Bulletins de paie marocains simplifiés : CNSS, AMO, frais professionnels, IR. Taux "
        + "et barèmes configurables, à vérifier avec la réglementation en vigueur")
public class PayrollController {

    private final PayrollService service;

    @PostMapping("/payroll/{employeeId}/{year}/{month}")
    @Operation(summary = "Générer le bulletin d'un mois",
            description = "Depuis le salaire du contrat en cours ce mois-là et les personnes à charge de l'employé. "
                    + "Une seule fois par mois, jamais pour un mois à venir. Publie payroll.generated")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Bulletin généré",
                    content = @Content(schema = @Schema(implementation = PayslipDTO.class))),
            @ApiResponse(responseCode = "400", description = "Mois invalide, ou à venir", content = @Content),
            @ApiResponse(responseCode = "404", description = "Employé introuvable", content = @Content),
            @ApiResponse(responseCode = "409", description = "Déjà généré, ou aucun contrat ce mois-là", content = @Content),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content),
            @ApiResponse(responseCode = "403", description = "Réservé au rôle HR_ADMIN", content = @Content)
    })
    public ResponseEntity<PayslipDTO> generate(@Parameter(hidden = true) Authentication authentication,
                                               @PathVariable @Parameter(description = "Identifiant de l'employé") Long employeeId,
                                               @PathVariable @Parameter(description = "Année", example = "2026") int year,
                                               @PathVariable @Parameter(description = "Mois, de 1 à 12", example = "12") int month) {
        PayslipDTO payslip = service.generate(authentication.getName(), employeeId, year, month);
        return ResponseEntity.created(ServletUriComponentsBuilder.fromCurrentRequest().build().toUri()).body(payslip);
    }

    @GetMapping("/payroll/{employeeId}/{year}/{month}")
    @Operation(summary = "Consulter le bulletin d'un mois", description = "Pour HR_ADMIN et l'employé lui-même")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Bulletin trouvé",
                    content = @Content(schema = @Schema(implementation = PayslipDTO.class))),
            @ApiResponse(responseCode = "400", description = "Mois invalide", content = @Content),
            @ApiResponse(responseCode = "404", description = "Pas de bulletin ce mois-là, ou celui d'un autre employé",
                    content = @Content),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content),
            @ApiResponse(responseCode = "403", description = "Réservé aux rôles EMPLOYEE, MANAGER et HR_ADMIN", content = @Content)
    })
    public PayslipDTO findOne(@Parameter(hidden = true) Authentication authentication,
                              @PathVariable @Parameter(description = "Identifiant de l'employé") Long employeeId,
                              @PathVariable @Parameter(description = "Année", example = "2026") int year,
                              @PathVariable @Parameter(description = "Mois, de 1 à 12", example = "12") int month) {
        return service.findOne(CurrentUser.from(authentication), employeeId, year, month);
    }

    @GetMapping(value = "/payroll/{employeeId}/{year}/{month}/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @Operation(summary = "Télécharger le bulletin d'un mois en PDF", description = "Pour HR_ADMIN et l'employé lui-même")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Le bulletin en PDF",
                    content = @Content(mediaType = MediaType.APPLICATION_PDF_VALUE)),
            @ApiResponse(responseCode = "400", description = "Mois invalide", content = @Content),
            @ApiResponse(responseCode = "404", description = "Pas de bulletin ce mois-là, ou celui d'un autre employé",
                    content = @Content),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content),
            @ApiResponse(responseCode = "403", description = "Réservé aux rôles EMPLOYEE, MANAGER et HR_ADMIN", content = @Content)
    })
    public ResponseEntity<byte[]> exportPdf(@Parameter(hidden = true) Authentication authentication,
                                            @PathVariable @Parameter(description = "Identifiant de l'employé") Long employeeId,
                                            @PathVariable @Parameter(description = "Année", example = "2026") int year,
                                            @PathVariable @Parameter(description = "Mois, de 1 à 12", example = "12") int month) {
        PayrollService.PayslipFile file = service.exportPdf(CurrentUser.from(authentication), employeeId, year, month);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(file.name()).build()
                        .toString())
                .body(file.content());
    }

    @GetMapping("/employees/me/payslips")
    @Operation(summary = "Mes bulletins de paie", description = "Les plus récents d'abord")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Liste des bulletins"),
            @ApiResponse(responseCode = "404", description = "Aucune fiche pour ce compte", content = @Content),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content),
            @ApiResponse(responseCode = "403", description = "Réservé aux rôles EMPLOYEE, MANAGER et HR_ADMIN", content = @Content)
    })
    public List<PayslipDTO> findMine(@Parameter(hidden = true) Authentication authentication) {
        return service.findMine(authentication.getName());
    }

    @GetMapping("/employees/{id}/payslips")
    @Operation(summary = "Bulletins d'un employé", description = "Les plus récents d'abord")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Liste des bulletins"),
            @ApiResponse(responseCode = "404", description = "Employé introuvable", content = @Content),
            @ApiResponse(responseCode = "401", description = "Token absent ou invalide", content = @Content),
            @ApiResponse(responseCode = "403", description = "Réservé au rôle HR_ADMIN", content = @Content)
    })
    public List<PayslipDTO> findByEmployee(@PathVariable @Parameter(description = "Identifiant de l'employé") Long id) {
        return service.findByEmployee(id);
    }
}
