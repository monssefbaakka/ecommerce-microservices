package com.monssef.productservice.product.dto;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Null;
import jakarta.validation.constraints.Size;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

// Everything but the stock: orders change it at any time, the value the ADMIN has read may already be old
@Schema(description = "Modification d'un produit, sans son stock")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ProductUpdateRequest {

    @NotBlank(message = "Le nom est obligatoire")
    @Size(max = 150, message = "Le nom ne doit pas dépasser 150 caractères")
    @Schema(description = "Nom", example = "iPhone 15")
    private String name;

    @Size(max = 1000, message = "La description ne doit pas dépasser 1000 caractères")
    @Schema(description = "Description facultative", example = "128 GB")
    private String description;

    @NotNull(message = "Le prix est obligatoire")
    @DecimalMin(value = "0.01", message = "Le prix doit être supérieur à 0")
    @Digits(integer = 8, fraction = 2, message = "Le prix est invalide")
    @Schema(description = "Prix unitaire, 2 décimales au plus", example = "999.99")
    private BigDecimal price;

    @NotNull(message = "L'identifiant de la catégorie est obligatoire")
    @Schema(description = "Identifiant d'une catégorie existante", example = "1")
    private Long categoryId;

    // Refused (400) rather than ignored: a client that still sends it would believe the stock was changed
    @Null(message = "Le stock se modifie avec POST /api/products/\\{id\\}/stock-adjustments")
    @Schema(hidden = true)
    private Integer stock;
}
