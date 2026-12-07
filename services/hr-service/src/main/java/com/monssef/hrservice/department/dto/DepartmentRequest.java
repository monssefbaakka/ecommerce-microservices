package com.monssef.hrservice.department.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Schema(description = "Création ou modification d'un département")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class DepartmentRequest {

    @NotBlank(message = "Le code est obligatoire")
    @Size(max = 20, message = "Le code ne doit pas dépasser 20 caractères")
    @Pattern(regexp = "[A-Za-z0-9_-]*", message = "Le code ne contient que des lettres, chiffres, - et _")
    @Schema(description = "Code court unique, enregistré en majuscules", example = "FIN")
    private String code;

    @NotBlank(message = "Le nom est obligatoire")
    @Size(max = 100, message = "Le nom ne doit pas dépasser 100 caractères")
    @Schema(description = "Nom unique, insensible à la casse", example = "Finance")
    private String name;

    @Size(max = 500, message = "La description ne doit pas dépasser 500 caractères")
    @Schema(description = "Description facultative", example = "Comptabilité et contrôle de gestion")
    private String description;
}
