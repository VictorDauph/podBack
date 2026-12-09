package com.pod.back.products;

import com.pod.back.entities.Product;
import com.pod.back.entities.ProductVariant;
import com.pod.back.enums.GenerationStatus;
import com.pod.back.printful.PrintfulService;
import com.pod.back.printful.dto.CatalogProductDetailResponse;
import com.pod.back.printful.dto.CatalogVariant;
import com.pod.back.repositories.ProductRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

// Toutes les heures (à l'heure pile), relit le coût de production courant au catalogue Printful
// pour chaque produit disponible et recalcule le prix de vente (coût x
// Product.markupMultiplier) -- Printful peut changer ses coûts sans préavis, ce job garde nos
// prix à jour sans qu'il faille y penser manuellement. Si le prix change, le nouveau retail_price
// est aussi poussé sur la sync variant Printful (dashboard/facture) via
// PrintfulService.updateSyncVariantPrice -- le rythme des appels Printful est géré par
// PrintfulRateLimiter (partagé avec ProductGenerationRunner), pas par un sleep local ici.
@Component
public class ProductPricingScheduler {

    private static final Logger log = LoggerFactory.getLogger(ProductPricingScheduler.class);

    private final ProductRepository productRepository;
    private final PrintfulService printfulService;

    public ProductPricingScheduler(ProductRepository productRepository, PrintfulService printfulService) {
        this.productRepository = productRepository;
        this.printfulService = printfulService;
    }

    @Scheduled(cron = "0 0 * * * *")
    @Transactional
    public void refreshPrices() {
        // Seuls les produits avec une politique de marge (donc issus de generateFromDesign) ont
        // quelque chose à recalculer -- un produit créé à la main (sans variante) est ignoré.
        List<Product> products = productRepository.findAvailable(LocalDateTime.now(), GenerationStatus.READY).stream()
                .filter(p -> p.getMarkupMultiplier() != null && !p.getVariants().isEmpty())
                .toList();

        // Un appel catalogue par produit Printful distinct plutôt qu'un par variante.
        Map<Long, List<Product>> byCatalogProductId = products.stream()
                .collect(Collectors.groupingBy(Product::getPrintfulCatalogProductId));

        byCatalogProductId.forEach(this::refreshCatalogProductGroup);

        productRepository.saveAll(products);
        log.info("Rafraîchissement horaire des prix : {} produit(s) traités sur {} groupe(s) catalogue",
                products.size(), byCatalogProductId.size());
    }

    private void refreshCatalogProductGroup(long catalogProductId, List<Product> products) {
        CatalogProductDetailResponse catalogProduct;
        try {
            catalogProduct = printfulService.getCatalogProduct(catalogProductId);
        } catch (RuntimeException e) {
            // Un échec Printful sur un groupe (timeout, 5xx...) ne doit pas empêcher de
            // rafraîchir les autres groupes de ce passage -- on retentera à la prochaine heure.
            log.warn("Rafraîchissement des prix : échec de lecture du catalogue Printful "
                    + "(printfulCatalogProductId={}), produits ignorés pour ce passage", catalogProductId, e);
            return;
        }

        for (Product product : products) {
            for (ProductVariant variant : product.getVariants()) {
                Optional<BigDecimal> cost = findCost(catalogProduct, variant.getPrintfulCatalogVariantId());
                if (cost.isEmpty()) {
                    log.warn("Rafraîchissement des prix : variant catalogue introuvable "
                                    + "(printfulCatalogVariantId={}) pour le produit local {}",
                            variant.getPrintfulCatalogVariantId(), product.getId());
                    continue;
                }

                BigDecimal oldPrice = variant.getPrice();
                BigDecimal newPrice = cost.get().multiply(product.getMarkupMultiplier())
                        .setScale(2, RoundingMode.HALF_UP);
                variant.setProductionCost(cost.get());
                variant.setPrice(newPrice);

                if (newPrice.compareTo(oldPrice) != 0) {
                    pushPriceToPrintful(variant, newPrice);
                }
            }
        }
    }

    private void pushPriceToPrintful(ProductVariant variant, BigDecimal newPrice) {
        if (variant.getPrintfulSyncVariantId() == null) {
            return;
        }
        try {
            printfulService.updateSyncVariantPrice(variant.getPrintfulSyncVariantId(), newPrice);
        } catch (RuntimeException e) {
            // Le prix local est déjà mis à jour -- un échec ici désynchronise juste le
            // dashboard/facture Printful jusqu'au prochain passage où le prix (re)changera.
            log.warn("Rafraîchissement des prix : échec de mise à jour du prix Printful "
                    + "(printfulSyncVariantId={})", variant.getPrintfulSyncVariantId(), e);
        }
    }

    private Optional<BigDecimal> findCost(CatalogProductDetailResponse catalogProduct, long catalogVariantId) {
        return catalogProduct.variants().stream()
                .filter(v -> v.id() == catalogVariantId)
                .findFirst()
                .map(CatalogVariant::price)
                .map(BigDecimal::new);
    }
}
