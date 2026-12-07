package com.monssef.hrservice.contract.dto;

import com.monssef.hrservice.contract.ContractType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;

@Schema(description = "Nouveau contrat d'un employé")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ContractRequest {

    @NotNull(message = "Le type de contrat est obligatoire")
    @Schema(description = "PERMANENT (CDI), FIXED_TERM (CDD), INTERNSHIP (stage) ou APPRENTICESHIP (apprentissage)",
            example = "PERMANENT")
    private ContractType type;

    @NotNull(message = "La date de début est obligatoire")
    @Schema(description = "Premier jour, pas avant l'embauche", example = "2024-09-01")
    private LocalDate startDate;

    @Schema(description = "Dernier jour, inclus : interdit pour un CDI, obligatoire pour les autres types",
            example = "2025-08-31")
    private LocalDate endDate;

    @NotNull(message = "Le salaire est obligatoire")
    @DecimalMin(value = "0.01", message = "Le salaire doit être supérieur à 0")
    @Digits(integer = 8, fraction = 2, message = "Le salaire est invalide")
    @Schema(description = "Salaire brut mensuel, 2 décimales au plus", example = "3200.00")
    private BigDecimal grossMonthlySalary;

    @NotNull(message = "La durée hebdomadaire est obligatoire")
    @DecimalMin(value = "0.5", message = "La durée hebdomadaire doit être d'au moins 0,5 heure")
    @DecimalMax(value = "48", message = "La durée hebdomadaire ne doit pas dépasser 48 heures")
    @Digits(integer = 2, fraction = 1, message = "La durée hebdomadaire est invalide")
    @Schema(description = "Heures par semaine, 1 décimale au plus", example = "35")
    private BigDecimal weeklyHours;
}
