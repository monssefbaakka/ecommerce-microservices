package com.monssef.hrservice.position.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Schema(description = "Création ou modification d'un poste")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PositionRequest {

    @NotBlank(message = "L'intitulé est obligatoire")
    @Size(max = 100, message = "L'intitulé ne doit pas dépasser 100 caractères")
    @Schema(description = "Intitulé, unique dans le département", example = "Comptable")
    private String title;

    @Size(max = 500, message = "La description ne doit pas dépasser 500 caractères")
    @Schema(description = "Description facultative", example = "Tient la comptabilité fournisseurs")
    private String description;

    @NotNull(message = "L'identifiant du département est obligatoire")
    @Schema(description = "Identifiant d'un département existant", example = "1")
    private Long departmentId;
}
