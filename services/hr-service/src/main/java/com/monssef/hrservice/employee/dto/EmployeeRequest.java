package com.monssef.hrservice.employee.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

// The status and the termination date are not in it: they change through POST /api/hr/employees/{id}/termination
@Schema(description = "Création ou modification d'une fiche employé")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EmployeeRequest {

    @NotBlank(message = "Le matricule est obligatoire")
    @Size(max = 20, message = "Le matricule ne doit pas dépasser 20 caractères")
    @Pattern(regexp = "[A-Za-z0-9_-]*", message = "Le matricule ne contient que des lettres, chiffres, - et _")
    @Schema(description = "Matricule unique", example = "E-0042")
    private String employeeNumber;

    @NotBlank(message = "Le prénom est obligatoire")
    @Size(max = 100, message = "Le prénom ne doit pas dépasser 100 caractères")
    @Schema(example = "Amina")
    private String firstName;

    @NotBlank(message = "Le nom est obligatoire")
    @Size(max = 100, message = "Le nom ne doit pas dépasser 100 caractères")
    @Schema(example = "Benali")
    private String lastName;

    @NotBlank(message = "L'email est obligatoire")
    @Email(message = "L'email est invalide")
    @Size(max = 255, message = "L'email ne doit pas dépasser 255 caractères")
    @Schema(description = "Email de son compte auth-service, unique", example = "amina.benali@example.com")
    private String email;

    @Size(max = 30, message = "Le téléphone ne doit pas dépasser 30 caractères")
    @Pattern(regexp = "[0-9+() .-]*", message = "Le téléphone est invalide")
    @Schema(description = "Téléphone facultatif", example = "+212 6 12 34 56 78")
    private String phone;

    @NotNull(message = "La date d'embauche est obligatoire")
    @Schema(description = "Date d'embauche", example = "2024-09-01")
    private LocalDate hireDate;

    @NotNull(message = "L'identifiant du poste est obligatoire")
    @Schema(description = "Identifiant d'un poste existant", example = "3")
    private Long positionId;

    @Schema(description = "Identifiant du manager direct, un employé actif ; absent en haut de l'organisation",
            example = "7")
    private Long managerId;

    // Left out of the JSON, it is 0 (EmployeeMapper), on a creation as on a PUT that replaces the record
    @Min(value = 0, message = "Le nombre de personnes à charge ne peut pas être négatif")
    @Max(value = 20, message = "Le nombre de personnes à charge ne doit pas dépasser 20")
    @Schema(description = "Personnes à charge (conjoint, enfants), pour la déduction de l'IR ; 0 par défaut",
            example = "2")
    private Integer dependents;
}
