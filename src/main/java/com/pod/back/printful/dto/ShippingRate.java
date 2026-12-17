package com.pod.back.printful.dto;

import com.fasterxml.jackson.annotation.JsonAlias;

// Un tarif renvoyé par POST /shipping/rates. id = méthode à repasser telle quelle dans le champ
// "shipping" de POST /orders (ex: "STANDARD"). rate est une chaîne décimale ("4.79").
public record ShippingRate(
        String id,
        String name,
        String rate,
        String currency,
        @JsonAlias("minDeliveryDays") Integer minDeliveryDays,
        @JsonAlias("maxDeliveryDays") Integer maxDeliveryDays
) {
}
