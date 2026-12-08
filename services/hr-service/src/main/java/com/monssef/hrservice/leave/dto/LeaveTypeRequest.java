package com.monssef.hrservice.leave.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Schema(description = "Création ou modification d'un type de congé")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class LeaveTypeRequest {

    @NotBlank(message = "Le code est obligatoire")
    @Size(max = 20, message = "Le code ne doit pas dépasser 20 caractères")
    @Pattern(regexp = "[A-Za-z0-9_-]*", message = "Le code ne contient que des lettres, chiffres, - et _")
    @Schema(description = "Code court unique, enregistré en majuscules", example = "ANNUAL")
    private String code;

    @NotBlank(message = "Le nom est obligatoire")
    @Size(max = 100, message = "Le nom ne doit pas dépasser 100 caractères")
    @Schema(description = "Nom unique, insensible à la casse", example = "Congé annuel")
    private String name;

    @Min(value = 1, message = "Le nombre de jours par an doit être d'au moins 1")
    @Max(value = 366, message = "Le nombre de jours par an ne doit pas dépasser 366")
    @Schema(description = "Jours ouvrés par an. Absent : le type n'est pas décompté d'un solde (maladie, sans solde)",
            example = "18")
    private Integer annualDays;
}
