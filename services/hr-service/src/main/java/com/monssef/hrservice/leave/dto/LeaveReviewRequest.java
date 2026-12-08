package com.monssef.hrservice.leave.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Schema(description = "Décision sur une demande de congé")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class LeaveReviewRequest {

    @Size(max = 500, message = "Le commentaire ne doit pas dépasser 500 caractères")
    @Schema(description = "Facultatif pour une validation, obligatoire pour un refus", example = "Période de clôture")
    private String comment;
}
