package com.pod.back.orders;

import com.pod.back.entities.Address;
import com.pod.back.entities.ProductVariant;
import com.pod.back.printful.PrintfulService;
import com.pod.back.printful.dto.ShippingRate;
import com.pod.back.printful.dto.ShippingRatesRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Comparator;
import java.util.List;

// Politique "forfait inclus + livraison offerte" :
//  - chaque unité vendue embarque déjà Product.includedShipping dans son prix ;
//  - si le sous-total atteint shop.shipping.free-threshold, la livraison est offerte (0 €) ;
//  - sinon le client paie seulement la différence entre le tarif Printful réel et le forfait
//    déjà inclus dans ses articles (jamais négatif).
// Le tarif réel est toujours demandé à Printful (dépend du pays, du nombre et du type
// d'articles), y compris au-dessus du seuil, pour mémoriser le coût réel sur la commande.
@Service
public class ShippingService {

    private final PrintfulService printfulService;
    private final BigDecimal freeThreshold;
    private final String currency;

    public ShippingService(PrintfulService printfulService,
                           @Value("${shop.shipping.free-threshold:50.00}") BigDecimal freeThreshold,
                           @Value("${shop.shipping.currency:EUR}") String currency) {
        this.printfulService = printfulService;
        this.freeThreshold = freeThreshold;
        this.currency = currency;
    }

    public record Line(ProductVariant variant, int quantity) {
    }

    public record Quote(
            BigDecimal subtotal,
            // Frais facturés au client, en plus du sous-total.
            BigDecimal customerShippingCost,
            // Ce que Printful nous facturera pour l'envoi (estimation au moment du devis).
            BigDecimal realShippingCost,
            String shippingMethod,
            String shippingMethodName,
            Integer minDeliveryDays,
            Integer maxDeliveryDays,
            boolean freeShipping,
            // Montant restant pour obtenir la livraison offerte (0 si déjà atteint).
            BigDecimal amountUntilFreeShipping,
            BigDecimal freeShippingThreshold,
            String currency
    ) {
        public BigDecimal total() {
            return subtotal.add(customerShippingCost);
        }
    }

    public Quote quote(List<Line> lines, Address address) {
        BigDecimal subtotal = BigDecimal.ZERO;
        BigDecimal includedShipping = BigDecimal.ZERO;
        for (Line line : lines) {
            BigDecimal qty = BigDecimal.valueOf(line.quantity());
            subtotal = subtotal.add(line.variant().getPrice().multiply(qty));
            includedShipping = includedShipping.add(
                    line.variant().getProduct().includedShippingOrZero().multiply(qty));
        }
        subtotal = money(subtotal);

        ShippingRate rate = cheapestRate(lines, address);
        BigDecimal realCost = money(new BigDecimal(rate.rate()));

        boolean free = subtotal.compareTo(freeThreshold) >= 0;
        BigDecimal customerCost = free
                ? BigDecimal.ZERO
                : realCost.subtract(includedShipping).max(BigDecimal.ZERO);

        return new Quote(
                subtotal,
                money(customerCost),
                realCost,
                rate.id(),
                rate.name(),
                rate.minDeliveryDays(),
                rate.maxDeliveryDays(),
                free,
                money(freeThreshold.subtract(subtotal).max(BigDecimal.ZERO)),
                money(freeThreshold),
                currency
        );
    }

    private ShippingRate cheapestRate(List<Line> lines, Address address) {
        ShippingRatesRequest request = new ShippingRatesRequest(
                new ShippingRatesRequest.Recipient(
                        address.getStreet(), address.getCity(), address.getCountryCode(), null,
                        address.getZipCode()),
                lines.stream()
                        .map(line -> new ShippingRatesRequest.Item(
                                String.valueOf(line.variant().getPrintfulCatalogVariantId()), line.quantity()))
                        .toList(),
                currency);

        List<ShippingRate> rates = printfulService.getShippingRates(request);
        ShippingRate cheapest = rates.stream()
                .filter(r -> r.rate() != null)
                .min(Comparator.comparing(r -> new BigDecimal(r.rate())))
                .orElseThrow(() -> new IllegalArgumentException(
                        "Livraison impossible vers ce pays (" + address.getCountryCode() + ")"));

        // Garde-fou : sans conversion, Printful renvoie de l'USD -- on refuse plutôt que de
        // facturer un montant dans la mauvaise devise.
        if (cheapest.currency() != null && !currency.equalsIgnoreCase(cheapest.currency())) {
            throw new IllegalStateException("Tarif Printful renvoyé en " + cheapest.currency()
                    + " au lieu de " + currency);
        }
        return cheapest;
    }

    private static BigDecimal money(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP);
    }
}
