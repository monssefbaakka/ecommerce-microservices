package com.monssef.hrservice.position.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Schema(description = "Poste d'un département")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PositionDTO {

    @Schema(description = "Identifiant", example = "1")
    private Long id;

    @Schema(description = "Intitulé", example = "Comptable")
    private String title;

    @Schema(description = "Description", example = "Tient la comptabilité fournisseurs")
    private String description;

    @Schema(description = "Identifiant du département", example = "1")
    private Long departmentId;

    @Schema(description = "Nom du département", example = "Finance")
    private String departmentName;

    @Schema(description = "Date de création")
    private Instant createdAt;
}
