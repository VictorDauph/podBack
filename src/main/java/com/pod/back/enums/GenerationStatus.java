package com.pod.back.enums;

// Avancement de la création automatique d'un Product (ProductService.generateFromDesign) côté
// Printful -- PENDING tant que le worker en arrière-plan n'a pas encore traité ce produit.
public enum GenerationStatus {
    PENDING,
    READY,
    FAILED
}
