package com.monssef.hrservice.contract.dto;

import com.monssef.hrservice.contract.ContractType;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

@Schema(description = "Contrat de travail d'un employé")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ContractDTO {

    @Schema(description = "Identifiant", example = "1")
    private Long id;

    @Schema(description = "Identifiant de l'employé", example = "4")
    private Long employeeId;

    @Schema(description = "PERMANENT (CDI), FIXED_TERM (CDD), INTERNSHIP (stage) ou APPRENTICESHIP (apprentissage)")
    private ContractType type;

    @Schema(description = "Premier jour", example = "2024-09-01")
    private LocalDate startDate;

    @Schema(description = "Dernier jour, inclus ; absent pour un CDI en cours", example = "2025-08-31")
    private LocalDate endDate;

    @Schema(description = "Salaire brut mensuel", example = "3200.00")
    private BigDecimal grossMonthlySalary;

    @Schema(description = "Heures par semaine", example = "35.0")
    private BigDecimal weeklyHours;

    @Schema(description = "Date de création")
    private Instant createdAt;
}
