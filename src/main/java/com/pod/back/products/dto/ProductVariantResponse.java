package com.pod.back.products.dto;

import com.pod.back.entities.ProductVariant;

import java.math.BigDecimal;

public record ProductVariantResponse(
        Long id,
        String size,
        String color,
        BigDecimal price,
        BigDecimal productionCost,
        Long printfulCatalogVariantId,
        Long printfulSyncVariantId,
        String mockupUrl
) {
    public static ProductVariantResponse from(ProductVariant variant) {
        return new ProductVariantResponse(
                variant.getId(),
                variant.getSize(),
                variant.getColor(),
                variant.getPrice(),
                variant.getProductionCost(),
                variant.getPrintfulCatalogVariantId(),
                variant.getPrintfulSyncVariantId(),
                variant.getMockupUrl()
        );
    }
}
