package com.pod.back.products.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

// Une taille/variant catalogue à créer pour le produit (CreateProductRequest.sizes).
public record ProductVariantInput(
        @Schema(example = "M") String size,
        @NotNull @Schema(example = "4017") Long printfulCatalogVariantId
) {
}
