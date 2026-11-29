package com.monssef.productservice.product.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Schema(description = "Unités ajoutées au stock (positif) ou retirées (négatif)")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class StockAdjustmentRequest {

    @NotNull(message = "La quantité est obligatoire")
    @Min(value = -1_000_000, message = "La quantité doit être comprise entre -1000000 et 1000000")
    @Max(value = 1_000_000, message = "La quantité doit être comprise entre -1000000 et 1000000")
    @Schema(description = "Unités à ajouter, ou à retirer si négatif", example = "25")
    private Integer delta;
}
