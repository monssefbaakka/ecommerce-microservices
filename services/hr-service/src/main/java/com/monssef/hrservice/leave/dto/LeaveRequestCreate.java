package com.monssef.hrservice.leave.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

@Schema(description = "Demande de congé de l'employé connecté")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LeaveRequestCreate {

    @NotNull(message = "Le type de congé est obligatoire")
    @Schema(description = "Identifiant du type de congé", example = "1")
    private Long leaveTypeId;

    @NotNull(message = "La date de début est obligatoire")
    @Schema(description = "Premier jour d'absence", example = "2026-12-21")
    private LocalDate startDate;

    @NotNull(message = "La date de fin est obligatoire")
    @Schema(description = "Dernier jour d'absence, inclus", example = "2026-12-24")
    private LocalDate endDate;

    @Size(max = 500, message = "Le motif ne doit pas dépasser 500 caractères")
    @Schema(description = "Motif facultatif", example = "Vacances en famille")
    private String reason;
}
