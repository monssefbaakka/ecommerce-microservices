package com.monssef.hrservice.leave.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Schema(description = "Solde de congé d'un employé pour un type et une année")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class LeaveBalanceDTO {

    @Schema(description = "Identifiant du type de congé", example = "1")
    private Long leaveTypeId;

    @Schema(description = "Code du type", example = "ANNUAL")
    private String leaveTypeCode;

    @Schema(description = "Nom du type", example = "Congé annuel")
    private String leaveTypeName;

    @Schema(description = "Année civile", example = "2026")
    private int year;

    @Schema(description = "Jours ouvrés acquis pour l'année", example = "18")
    private int totalDays;

    @Schema(description = "Jours pris par les demandes approuvées", example = "5")
    private int usedDays;

    @Schema(description = "Jours des demandes en attente de décision", example = "2")
    private int pendingDays;

    @Schema(description = "Jours encore disponibles pour une nouvelle demande : acquis - pris - en attente",
            example = "11")
    private int availableDays;
}
