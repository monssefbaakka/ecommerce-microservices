package com.monssef.hrservice.leave.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Schema(description = "Type de congé")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class LeaveTypeDTO {

    @Schema(description = "Identifiant", example = "1")
    private Long id;

    @Schema(description = "Code court, en majuscules", example = "ANNUAL")
    private String code;

    @Schema(description = "Nom", example = "Congé annuel")
    private String name;

    @Schema(description = "Jours ouvrés par an ; absent quand le type n'est pas décompté d'un solde", example = "18")
    private Integer annualDays;

    @Schema(description = "Date de création")
    private Instant createdAt;
}
