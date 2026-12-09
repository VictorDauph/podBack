package com.pod.back.printful.dto;

import java.util.List;

// Corps envoyé à POST /store/products. La réponse Printful ne renvoie que le sync_product créé
// (pas les sync_variants) -- voir PrintfulService.createSyncProduct qui rappelle GET
// /store/products/{id} juste après pour récupérer les sync variant ids.
public record CreateSyncProductRequest(
        SyncProductPayload syncProduct,
        List<SyncVariantPayload> syncVariants
) {
}
