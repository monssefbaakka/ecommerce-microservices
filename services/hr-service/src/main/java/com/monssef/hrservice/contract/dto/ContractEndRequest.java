package com.monssef.hrservice.contract.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

@Schema(description = "Fin anticipée d'un contrat")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ContractEndRequest {

    @NotNull(message = "La date de fin est obligatoire")
    @Schema(description = "Dernier jour, inclus : pas avant le début, pas après la fin prévue", example = "2025-03-31")
    private LocalDate endDate;
}
