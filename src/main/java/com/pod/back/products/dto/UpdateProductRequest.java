package com.pod.back.products.dto;

import jakarta.validation.constraints.NotBlank;

import java.time.LocalDateTime;

public record UpdateProductRequest(
        @NotBlank String name,
        String description,
        LocalDateTime availableUntil,
        String category,
        Long printfulCatalogProductId,
        String designImageUrl,
        String mockupPlacement
) {
}
