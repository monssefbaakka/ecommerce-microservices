package com.monssef.hrservice.payroll.dto;

import com.monssef.hrservice.contract.ContractType;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;

@Schema(description = "Bulletin de paie d'un mois, en dirhams. Taux et barèmes à vérifier avec la réglementation "
        + "marocaine en vigueur")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PayslipDTO {

    @Schema(description = "Identifiant", example = "1")
    private Long id;

    @Schema(description = "Identifiant de l'employé", example = "4")
    private Long employeeId;

    @Schema(description = "Matricule", example = "E-0042")
    private String employeeNumber;

    @Schema(description = "Prénom et nom", example = "Amina Benali")
    private String employeeName;

    @Schema(description = "Contrat dont le salaire est repris", example = "2")
    private Long contractId;

    @Schema(description = "Type de ce contrat")
    private ContractType contractType;

    @Schema(description = "Année", example = "2026")
    private int year;

    @Schema(description = "Mois (1 à 12)", example = "12")
    private int month;

    @Schema(description = "Personnes à charge au moment du calcul", example = "2")
    private int dependents;

    @Schema(description = "Salaire brut mensuel", example = "10000.00")
    private BigDecimal grossSalary;

    @Schema(description = "CNSS salariale (plafonnée)", example = "268.80")
    private BigDecimal cnssEmployee;

    @Schema(description = "CNSS patronale : part plafonnée, allocations familiales, taxe de formation "
            + "professionnelle", example = "1338.80")
    private BigDecimal cnssEmployer;

    @Schema(description = "AMO salariale", example = "226.00")
    private BigDecimal amoEmployee;

    @Schema(description = "AMO patronale", example = "411.00")
    private BigDecimal amoEmployer;

    @Schema(description = "Frais professionnels déduits avant l'IR", example = "2500.00")
    private BigDecimal professionalExpenses;

    @Schema(description = "Salaire net imposable : brut - frais professionnels - CNSS - AMO salariales",
            example = "7005.20")
    private BigDecimal taxableIncome;

    @Schema(description = "Réduction d'IR pour charges de famille, ce mois", example = "83.33")
    private BigDecimal familyDeduction;

    @Schema(description = "IR retenu ce mois", example = "518.23")
    private BigDecimal incomeTax;

    @Schema(description = "Net à payer : brut - CNSS - AMO - IR", example = "8986.97")
    private BigDecimal netSalary;

    @Schema(description = "Coût employeur : brut + CNSS et AMO patronales", example = "11749.80")
    private BigDecimal employerCost;

    @Schema(description = "Email du compte HR_ADMIN qui l'a généré", example = "hr@example.com")
    private String generatedBy;

    @Schema(description = "Date de génération")
    private Instant createdAt;
}
