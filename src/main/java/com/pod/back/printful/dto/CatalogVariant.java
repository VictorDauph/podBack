package com.pod.back.printful.dto;

// Variant du CATALOGUE Printful (pas une sync variant) -- "price" est le coût de production
// facturé par Printful, pas un prix de vente. Chaîne JSON comme les autres montants Printful.
public record CatalogVariant(
        long id,
        String size,
        String color,
        String price
) {
}
