package com.monssef.hrservice.leave.dto;

import com.monssef.hrservice.leave.LeaveRequestStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;

@Schema(description = "Demande de congé")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LeaveRequestDTO {

    @Schema(description = "Identifiant", example = "1")
    private Long id;

    @Schema(description = "Identifiant de l'employé", example = "4")
    private Long employeeId;

    @Schema(description = "Prénom et nom de l'employé", example = "Amina Benali")
    private String employeeName;

    @Schema(description = "Identifiant du type de congé", example = "1")
    private Long leaveTypeId;

    @Schema(description = "Code du type de congé", example = "ANNUAL")
    private String leaveTypeCode;

    @Schema(description = "Nom du type de congé", example = "Congé annuel")
    private String leaveTypeName;

    @Schema(description = "Premier jour d'absence", example = "2026-12-21")
    private LocalDate startDate;

    @Schema(description = "Dernier jour d'absence, inclus", example = "2026-12-24")
    private LocalDate endDate;

    @Schema(description = "Jours ouvrés décomptés (sans week-ends ni jours fériés)", example = "4")
    private int daysCount;

    @Schema(description = "Les mêmes jours par année civile, pour une demande à cheval sur deux années",
            example = "{\"2026\": 4}")
    private Map<Integer, Integer> daysByYear;

    @Schema(description = "PENDING, APPROVED, REJECTED ou CANCELLED")
    private LeaveRequestStatus status;

    @Schema(description = "Motif donné par l'employé", example = "Vacances en famille")
    private String reason;

    @Schema(description = "Email du compte qui a approuvé ou refusé la demande", example = "manager@example.com")
    private String reviewedBy;

    @Schema(description = "Date de la décision")
    private Instant reviewedAt;

    @Schema(description = "Commentaire de la décision", example = "Bonnes vacances")
    private String reviewComment;

    @Schema(description = "Date de la demande")
    private Instant createdAt;
}
