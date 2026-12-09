package com.monssef.hrservice.attendance.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Schema(description = "Résumé du pointage d'un employé sur un mois, jusqu'à aujourd'hui pour le mois en cours")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AttendanceSummaryDTO {

    @Schema(description = "Identifiant de l'employé", example = "4")
    private Long employeeId;

    @Schema(description = "Prénom et nom de l'employé", example = "Amina Benali")
    private String employeeName;

    @Schema(description = "Mois (yyyy-MM)", example = "2026-12")
    private String month;

    @Schema(description = "Jours ouvrés du mois entier pendant lesquels l'employé fait partie de l'entreprise",
            example = "22")
    private int workingDays;

    @Schema(description = "Jours pointés, retards et jours non ouvrés compris", example = "15")
    private int presentDays;

    @Schema(description = "Jours pointés en retard", example = "2")
    private int lateDays;

    @Schema(description = "Jours ouvrés passés sans pointage ni congé", example = "1")
    private int absentDays;

    @Schema(description = "Jours ouvrés de congé approuvé", example = "3")
    private int leaveDays;

    @Schema(description = "Total des minutes de retard", example = "40")
    private int lateMinutes;

    @Schema(description = "Total des minutes travaillées, sur les jours dont le départ est pointé", example = "7200")
    private int workedMinutes;

    @Schema(description = "Total des minutes supplémentaires", example = "90")
    private int overtimeMinutes;

    @Schema(description = "Jours passés pointés à l'arrivée mais pas au départ : leur temps n'est pas compté",
            example = "1")
    private int missingCheckOuts;
}
