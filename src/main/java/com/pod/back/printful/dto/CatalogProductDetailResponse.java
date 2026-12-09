package com.pod.back.printful.dto;

import java.util.List;

// Réponse de GET /products/{id} (catalogue Printful -- pas /store/products). Sert uniquement à
// lire le coût de production courant de chaque variant (PrintfulService.getCatalogProduct),
// d'où les champs produit ignorés.
public record CatalogProductDetailResponse(List<CatalogVariant> variants) {
}
