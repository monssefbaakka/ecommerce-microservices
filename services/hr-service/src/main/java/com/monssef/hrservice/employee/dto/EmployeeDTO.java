package com.monssef.hrservice.employee.dto;

import com.monssef.hrservice.employee.EmployeeStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDate;

@Schema(description = "Fiche d'un employé")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EmployeeDTO {

    @Schema(description = "Identifiant", example = "1")
    private Long id;

    @Schema(description = "Matricule", example = "E-0042")
    private String employeeNumber;

    @Schema(description = "Prénom", example = "Amina")
    private String firstName;

    @Schema(description = "Nom", example = "Benali")
    private String lastName;

    @Schema(description = "Email de son compte auth-service", example = "amina.benali@example.com")
    private String email;

    @Schema(description = "Téléphone", example = "+212 6 12 34 56 78")
    private String phone;

    @Schema(description = "Date d'embauche", example = "2024-09-01")
    private LocalDate hireDate;

    @Schema(description = "ACTIVE, ou TERMINATED après sa sortie")
    private EmployeeStatus status;

    @Schema(description = "Date de sortie, pour un employé TERMINATED", example = "2026-12-31")
    private LocalDate terminationDate;

    @Schema(description = "Identifiant du poste", example = "3")
    private Long positionId;

    @Schema(description = "Intitulé du poste", example = "Comptable")
    private String positionTitle;

    @Schema(description = "Identifiant du département du poste", example = "1")
    private Long departmentId;

    @Schema(description = "Nom du département du poste", example = "Finance")
    private String departmentName;

    @Schema(description = "Identifiant du manager direct, absent en haut de l'organisation", example = "7")
    private Long managerId;

    @Schema(description = "Prénom et nom du manager direct", example = "Karim Alaoui")
    private String managerName;

    @Schema(description = "Personnes à charge (conjoint, enfants), pour la déduction de l'IR", example = "2")
    private int dependents;

    @Schema(description = "Date de création de la fiche")
    private Instant createdAt;

    @Schema(description = "Date de la dernière modification")
    private Instant updatedAt;
}
