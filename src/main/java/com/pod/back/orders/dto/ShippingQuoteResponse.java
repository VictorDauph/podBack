package com.pod.back.orders.dto;

import com.pod.back.orders.ShippingService;

import java.math.BigDecimal;

// Réponse de POST /api/orders/quote : récapitulatif à afficher au checkout avant de créer la
// commande. Le coût réel Printful n'est volontairement pas exposé au client.
public record ShippingQuoteResponse(
        BigDecimal subtotal,
        BigDecimal shippingCost,
        BigDecimal total,
        String shippingMethod,
        String shippingMethodName,
        Integer minDeliveryDays,
        Integer maxDeliveryDays,
        boolean freeShipping,
        BigDecimal amountUntilFreeShipping,
        BigDecimal freeShippingThreshold,
        String currency
) {
    public static ShippingQuoteResponse from(ShippingService.Quote quote) {
        return new ShippingQuoteResponse(
                quote.subtotal(),
                quote.customerShippingCost(),
                quote.total(),
                quote.shippingMethod(),
                quote.shippingMethodName(),
                quote.minDeliveryDays(),
                quote.maxDeliveryDays(),
                quote.freeShipping(),
                quote.amountUntilFreeShipping(),
                quote.freeShippingThreshold(),
                quote.currency()
        );
    }
}
