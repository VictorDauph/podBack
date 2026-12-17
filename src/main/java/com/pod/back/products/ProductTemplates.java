package com.pod.back.products;

import java.math.BigDecimal;
import java.util.List;

// Catalogue restreint des types de produits déclinés automatiquement à partir d'un design
// (choisis manuellement sur le catalogue Printful -- voir la conversation : t-shirt, hoodie,
// poster, tote bag, stickers). Les ids catalogue sont figés en dur volontairement : pas de valeur
// à aller les chercher dynamiquement vu que la liste de produits proposés est elle-même fixée à
// la main et change rarement.
//
// Le prix de vente N'EST PAS figé ici : seul le multiplicateur de marge l'est. Le coût de
// production (qui peut changer côté Printful) est lu en direct au catalogue à la création
// (PrintfulService.getCatalogProduct) et multiplié par markupMultiplier -- voir
// ProductGenerationRunner. Le forfait livraison (includedShipping) s'y ajoute.
final class ProductTemplates {

    private ProductTemplates() {
    }

    record SizeOption(String size, long printfulCatalogVariantId) {
    }

    record Template(
            String category,
            long printfulCatalogProductId,
            // Placement au sens de l'API mockup-generator (GET /mockup-generator/printfiles/{id},
            // champ available_placements) -- PAS le même vocabulaire que les fichiers de sync
            // variant (toujours "default" là-bas, cf. ProductGenerationRunner). Vérifié en
            // direct sur le catalogue : "front" pour les vêtements/tote, "default" pour
            // poster/stickers qui n'ont qu'un seul emplacement nommé "default".
            String mockupPlacement,
            String color,
            List<SizeOption> sizes,
            BigDecimal markupMultiplier,
            // Forfait de livraison ajouté au prix de chaque unité (Product.includedShipping) --
            // proche du tarif Printful STANDARD du 1er article vers la France, à ajuster.
            BigDecimal includedShipping
    ) {
    }

    // Bella+Canvas 3001 (id catalogue 71), Black, S/M/L/XL.
    private static final Template T_SHIRT = new Template(
            "T-shirt", 71, "front", "Black",
            List.of(
                    new SizeOption("S", 4016),
                    new SizeOption("M", 4017),
                    new SizeOption("L", 4018),
                    new SizeOption("XL", 4019)
            ),
            new BigDecimal("2.8"), new BigDecimal("4.00"));

    // Gildan 18500 (id catalogue 146), Black, S/M/L/XL.
    private static final Template HOODIE = new Template(
            "Hoodie", 146, "front", "Black",
            List.of(
                    new SizeOption("S", 5530),
                    new SizeOption("M", 5531),
                    new SizeOption("L", 5532),
                    new SizeOption("XL", 5533)
            ),
            new BigDecimal("2.5"), new BigDecimal("5.00"));

    // Enhanced Matte Paper Poster cm (id catalogue 268), pas de couleur, 2 formats -- coût
    // différent par format, donc prix de vente différent même avec un multiplicateur unique.
    private static final Template POSTER = new Template(
            "Poster", 268, "default", null,
            List.of(
                    new SizeOption("30x40cm", 8948),
                    new SizeOption("50x70cm", 8952)
            ),
            new BigDecimal("2.5"), new BigDecimal("5.00"));

    // AS Colour 1001 (id catalogue 641), Black, taille unique.
    private static final Template TOTE_BAG = new Template(
            "Tote bag", 641, "front", "Black",
            List.of(new SizeOption(null, 16287)),
            new BigDecimal("1.8"), new BigDecimal("4.00"));

    // Kiss-Cut Stickers (id catalogue 358), un seul format pour l'instant.
    private static final Template STICKERS = new Template(
            "Stickers", 358, "default", null,
            List.of(new SizeOption("5.5×5.5 in", 10165)),
            new BigDecimal("2.5"), new BigDecimal("1.50"));

    static final List<Template> ALL = List.of(T_SHIRT, HOODIE, POSTER, TOTE_BAG, STICKERS);
}
