package com.pod.back.entities;

import com.pod.back.enums.GenerationStatus;
import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "products")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Product {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(columnDefinition = "TEXT")
    private String description;

    // Null = disponible indéfiniment (pas de drop). Dans le futur = compte à rebours affichable
    // côté client. Passée = produit automatiquement indisponible (ProductService.listAvailable,
    // isAvailable() ci-dessous) sans action manuelle.
    @Column(name = "available_until")
    private LocalDateTime availableUntil;

    // Attribut facultatif pour démarrer simplement
    @Column(nullable = true)
    private String category;

    // Produit du CATALOGUE Printful (espace d'identifiants différent des sync products) à partir
    // duquel les mockups sont générés (PrintfulService.generateMockup) et les sync variants créées.
    @Column(name = "printful_catalog_product_id")
    private Long printfulCatalogProductId;

    // Sync product Printful regroupant les ProductVariant ci-dessous (un sync product Printful
    // par Product local ; une sync variant par ProductVariant). Null tant qu'aucune variante n'a
    // été créée côté Printful.
    @Column(name = "printful_sync_product_id")
    private Long printfulSyncProductId;

    // Image de design source envoyée à Printful pour générer mockups et sync variants.
    @Column(name = "design_image_url")
    private String designImageUrl;

    // Emplacement d'impression (ex: "default", "front"), partagé par toutes les variantes de ce
    // produit.
    @Column(name = "mockup_placement")
    private String mockupPlacement;

    // Politique de marge (ProductTemplates.Template.markupMultiplier au moment de la création) --
    // conservée ici pour que ProductPricingScheduler puisse recalculer le prix plus tard sans
    // dépendre de ProductTemplates (qui peut évoluer). Null pour un produit créé à la main
    // (CreateProductRequest), qui n'a pas de variante donc rien à recalculer.
    @Column(name = "markup_multiplier", precision = 5, scale = 2)
    private BigDecimal markupMultiplier;

    // Forfait de livraison intégré au prix de vente de chaque unité (ProductTemplates) : prix =
    // coût x markupMultiplier + includedShipping. Sert aussi de "crédit livraison" déjà payé par
    // le client lors du calcul des frais de port (ShippingService). Null = 0.
    @Column(name = "included_shipping", precision = 10, scale = 2)
    private BigDecimal includedShipping;

    public BigDecimal includedShippingOrZero() {
        return includedShipping == null ? BigDecimal.ZERO : includedShipping;
    }

    // Prix de vente pour un coût de production Printful donné -- seul endroit où la formule est
    // définie (ProductGenerationRunner à la création, ProductPricingScheduler ensuite).
    public BigDecimal salePriceFor(BigDecimal productionCost) {
        return productionCost.multiply(markupMultiplier)
                .add(includedShippingOrZero())
                .setScale(2, java.math.RoundingMode.HALF_UP);
    }

    // PENDING à la création (ProductService.generateFromDesign crée la "coquille" tout de suite,
    // sans attendre Printful) -- ProductGenerationWorker passe à READY ou FAILED une fois les
    // appels Printful (coût, sync product, mockup) traités pour ce produit précis.
    @Enumerated(EnumType.STRING)
    @Column(name = "generation_status", nullable = false)
    @Builder.Default
    private GenerationStatus generationStatus = GenerationStatus.READY;

    // Message d'erreur si generationStatus = FAILED (diagnostic admin) -- null sinon.
    @Column(name = "generation_error", columnDefinition = "TEXT")
    private String generationError;

    @OneToMany(mappedBy = "product", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<ProductVariant> variants = new ArrayList<>();

    public boolean isAvailable() {
        return availableUntil == null || availableUntil.isAfter(LocalDateTime.now());
    }

    public boolean isReady() {
        return generationStatus == GenerationStatus.READY;
    }
}
