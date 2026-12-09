package com.pod.back.products.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

import java.time.LocalDateTime;

// Déclenche la création automatique d'un produit par template (ProductTemplates.ALL) à partir
// d'un seul design -- un sync product Printful + ses variantes par template créés.
public record GenerateProductsRequest(
        @NotBlank @Schema(example = "https://i.ibb.co/QtszQMz/cthulhu-detoure.png") String designImageUrl,
        @NotBlank @Schema(example = "Cthulhu Rising") String baseName,
        String description,
        // Null = disponible indéfiniment. Renseigné = drop éphémère (compte à rebours +
        // disparition automatique une fois passée).
        @Schema(example = "2026-01-15T23:59:59") LocalDateTime availableUntil
) {
}
