package com.pod.back.printful.dto;

import java.util.List;

// Corps de POST /shipping/rates (API Printful v1). Les items désignent des variants du
// CATALOGUE (variant_id), pas des sync variants : on peut donc chiffrer un panier sans rien créer
// côté Printful. currency force la conversion des tarifs (sinon USD par défaut).
public record ShippingRatesRequest(
        Recipient recipient,
        List<Item> items,
        String currency
) {
    public record Recipient(
            String address1,
            String city,
            String countryCode,
            String stateCode,
            String zip
    ) {
    }

    public record Item(
            String variantId,
            int quantity
    ) {
    }
}
