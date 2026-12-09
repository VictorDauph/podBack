package com.pod.back.printful.dto;

// Corps envoyé à PUT /store/variants/{id}. Mise à jour partielle (doc Printful : seuls les
// champs à modifier sont à renseigner) -- on ne touche ici qu'au prix de vente.
public record UpdateSyncVariantRequest(String retailPrice) {
}
