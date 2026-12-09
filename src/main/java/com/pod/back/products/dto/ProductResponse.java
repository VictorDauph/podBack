package com.pod.back.products.dto;

import com.pod.back.entities.Product;
import com.pod.back.enums.GenerationStatus;

import java.time.LocalDateTime;
import java.util.List;

public record ProductResponse(
        Long id,
        String name,
        String description,
        LocalDateTime availableUntil,
        // Calculé à partir de availableUntil (Product.isAvailable()) -- évite au client de
        // comparer la date lui-même pour un simple affichage conditionnel.
        boolean available,
        // PENDING = encore en cours de création côté Printful (pas de prix/mockup fiable tant
        // que READY) -- utile côté admin pour suivre generateFromDesign ; les clients publics ne
        // voient jamais ces états (ProductService.listAvailable/getById les filtrent).
        GenerationStatus generationStatus,
        String generationError,
        String category,
        Long printfulCatalogProductId,
        Long printfulSyncProductId,
        String designImageUrl,
        String mockupPlacement,
        List<ProductVariantResponse> variants
) {
    public static ProductResponse from(Product product) {
        return new ProductResponse(
                product.getId(),
                product.getName(),
                product.getDescription(),
                product.getAvailableUntil(),
                product.isAvailable(),
                product.getGenerationStatus(),
                product.getGenerationError(),
                product.getCategory(),
                product.getPrintfulCatalogProductId(),
                product.getPrintfulSyncProductId(),
                product.getDesignImageUrl(),
                product.getMockupPlacement(),
                product.getVariants().stream().map(ProductVariantResponse::from).toList()
        );
    }
}
