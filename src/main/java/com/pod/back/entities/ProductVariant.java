package com.pod.back.entities;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;

@Entity
@Table(name = "product_variants")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProductVariant {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    // Taille/couleur affichées côté client -- null si le produit n'a qu'une seule déclinaison
    // (ex: tote bag, stickers).
    private String size;

    private String color;

    // Prix de vente propre à cette variante : le coût de production Printful varie selon la
    // taille (ex: poster 30x40 vs 50x70), donc pas de prix unique partagé au niveau Product.
    // Null tant que ProductGenerationWorker n'a pas encore lu le coût catalogue (Product encore
    // PENDING).
    @Column(precision = 10, scale = 2)
    private BigDecimal price;

    // Coût de production Printful lu au catalogue au moment de la création (sert au suivi de
    // marge en interne -- pas exposé au prix de vente une fois figé, puisque le coût catalogue
    // peut changer après coup).
    @Column(name = "production_cost", precision = 10, scale = 2)
    private BigDecimal productionCost;

    // Variant du CATALOGUE Printful correspondant (sert à créer la sync variant ci-dessous),
    // gardé pour référence/debug -- pas utilisé directement à la commande.
    @Column(name = "printful_catalog_variant_id", nullable = false)
    private Long printfulCatalogVariantId;

    // Sync variant Printful : c'est cet id qui part dans la commande
    // (OrderService.markPaidAndPushToPrintful). Null tant que la sync variant n'a pas été créée.
    @Column(name = "printful_sync_variant_id")
    private Long printfulSyncVariantId;

    // Mockup propre à cette variante (varie surtout avec la couleur ; identique entre tailles
    // d'une même couleur).
    @Column(name = "mockup_url")
    private String mockupUrl;
}
