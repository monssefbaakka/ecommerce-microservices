package com.monssef.hrservice.employee.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

@Schema(description = "Sortie d'un employé")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class TerminationRequest {

    @NotNull(message = "La date de sortie est obligatoire")
    @Schema(description = "Dernier jour dans l'entreprise, pas avant l'embauche", example = "2026-12-31")
    private LocalDate terminationDate;
}
