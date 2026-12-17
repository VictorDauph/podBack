package com.pod.back.products.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

// Crée UN produit complet, choisi à la main (utile pour tester un printfulCatalogProductId/des
// tailles avant de les figer dans ProductTemplates) -- même pipeline que generateFromDesign : la
// coquille (PENDING) est créée tout de suite, puis ProductGenerationWorker traite le coût
// catalogue, la sync variant Printful et le mockup en arrière-plan.
public record CreateProductRequest(
        @NotBlank @Schema(example = "Cthulhu Rising - T-shirt") String name,
        String description,
        // Null = disponible indéfiniment une fois READY.
        @Schema(example = "2026-01-15T23:59:59") LocalDateTime availableUntil,
        @Schema(example = "T-shirt") String category,
        @NotNull @Schema(example = "71") Long printfulCatalogProductId,
        @NotBlank @Schema(example = "https://i.ibb.co/QtszQMz/cthulhu-detoure.png") String designImageUrl,
        // Vocabulaire de l'API mockup-generator (ex: "front", "default") -- voir
        // ProductTemplates pour le détail selon le produit catalogue.
        @NotBlank @Schema(example = "front") String mockupPlacement,
        @Schema(example = "Black") String color,
        @NotEmpty @Valid List<ProductVariantInput> sizes,
        @NotNull @DecimalMin("0.01") @Schema(example = "2.8") BigDecimal markupMultiplier,
        // Forfait livraison ajouté au prix de chaque unité (voir ProductTemplates). Null = 0.
        @DecimalMin("0.00") @Schema(example = "4.00") BigDecimal includedShipping
) {
}
