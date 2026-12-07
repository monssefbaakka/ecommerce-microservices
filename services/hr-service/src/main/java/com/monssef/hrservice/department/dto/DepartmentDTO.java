package com.monssef.hrservice.department.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Schema(description = "Département de l'entreprise")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class DepartmentDTO {

    @Schema(description = "Identifiant", example = "1")
    private Long id;

    @Schema(description = "Code court, en majuscules", example = "FIN")
    private String code;

    @Schema(description = "Nom", example = "Finance")
    private String name;

    @Schema(description = "Description", example = "Comptabilité et contrôle de gestion")
    private String description;

    @Schema(description = "Date de création")
    private Instant createdAt;
}
