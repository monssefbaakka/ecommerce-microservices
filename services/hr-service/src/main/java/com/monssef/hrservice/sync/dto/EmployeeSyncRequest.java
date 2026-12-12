package com.monssef.hrservice.sync.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

/**
 * An employee as hr-sync-service read them in SAP SuccessFactors, sent to PUT /internal/employees/{employeeNumber}.
 * The department and the position come by code and title, not by id: hr-service makes them when missing. The manager
 * comes by their number. Neither the phone nor the dependents: SAP does not give them, the record keeps its own.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EmployeeSyncRequest {

    @NotBlank(message = "Le prénom est obligatoire")
    @Size(max = 100, message = "Le prénom ne doit pas dépasser 100 caractères")
    private String firstName;

    @NotBlank(message = "Le nom est obligatoire")
    @Size(max = 100, message = "Le nom ne doit pas dépasser 100 caractères")
    private String lastName;

    @NotBlank(message = "L'email est obligatoire")
    @Email(message = "L'email est invalide")
    @Size(max = 255, message = "L'email ne doit pas dépasser 255 caractères")
    private String email;

    @NotNull(message = "La date d'embauche est obligatoire")
    private LocalDate hireDate;

    @NotBlank(message = "Le code du département est obligatoire")
    @Size(max = 20, message = "Le code du département ne doit pas dépasser 20 caractères")
    @Pattern(regexp = "[A-Za-z0-9_-]*", message = "Le code du département ne contient que des lettres, chiffres, - et _")
    private String departmentCode;

    // Used only when the department is made: an existing department keeps the name HR gave it
    @NotBlank(message = "Le nom du département est obligatoire")
    @Size(max = 100, message = "Le nom du département ne doit pas dépasser 100 caractères")
    private String departmentName;

    @NotBlank(message = "L'intitulé du poste est obligatoire")
    @Size(max = 100, message = "L'intitulé du poste ne doit pas dépasser 100 caractères")
    private String positionTitle;

    // Null at the top of the organization
    @Size(max = 20, message = "Le matricule du manager ne doit pas dépasser 20 caractères")
    @Pattern(regexp = "[A-Za-z0-9_-]*", message = "Le matricule du manager ne contient que des lettres, chiffres, - et _")
    private String managerNumber;

    // Set when the employee has left in SAP: their last day
    private LocalDate terminationDate;
}
