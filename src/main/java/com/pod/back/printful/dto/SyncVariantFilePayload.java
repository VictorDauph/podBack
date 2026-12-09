package com.pod.back.printful.dto;

// "type" peut être omis pour le placement "default" (doc Printful) ; on le renseigne toujours
// explicitement ici pour rester cohérent avec Product.mockupPlacement.
public record SyncVariantFilePayload(String type, String url) {
}
