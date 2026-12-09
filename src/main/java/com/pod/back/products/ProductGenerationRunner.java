package com.pod.back.products;

import com.pod.back.entities.Product;
import com.pod.back.entities.ProductVariant;
import com.pod.back.enums.GenerationStatus;
import com.pod.back.printful.PrintfulService;
import com.pod.back.printful.dto.CatalogProductDetailResponse;
import com.pod.back.printful.dto.CatalogVariant;
import com.pod.back.printful.dto.GenerateMockupRequest;
import com.pod.back.printful.dto.MockupItem;
import com.pod.back.printful.dto.MockupTaskStatusResult;
import com.pod.back.printful.dto.SyncProductDetailResponse;
import com.pod.back.printful.dto.SyncVariant;
import com.pod.back.printful.dto.SyncVariantFilePayload;
import com.pod.back.printful.dto.SyncVariantPayload;
import com.pod.back.repositories.ProductRepository;
import com.pod.back.storage.ImageStorageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

// Traitement Printful d'UN produit (coquille déjà créée par ProductService.generateFromDesign) :
// lit le coût catalogue, crée la sync variant, génère le mockup, puis passe le produit en READY
// (ou FAILED avec le message d'erreur, sans relancer). Appelé par ProductGenerationWorker, un
// produit à la fois -- un échec sur l'un n'affecte pas les autres.
@Component
public class ProductGenerationRunner {

    private static final Logger log = LoggerFactory.getLogger(ProductGenerationRunner.class);
    private static final String MOCKUP_KEY_PREFIX = "mockups";

    // Type de fichier attendu par POST /store/products pour le placement principal -- vocabulaire
    // différent de celui de l'API mockup-generator (Product.mockupPlacement) : "default" désigne
    // ici l'emplacement d'impression principal quel qu'il soit (doc Printful : peut même être omis
    // pour ce type), alors que le mockup-generator exige le nom littéral ("front", "back"...).
    private static final String SYNC_VARIANT_FILE_TYPE = "default";

    private final ProductRepository productRepository;
    private final PrintfulService printfulService;
    private final ImageStorageService imageStorageService;

    public ProductGenerationRunner(ProductRepository productRepository, PrintfulService printfulService,
                                    ImageStorageService imageStorageService) {
        this.productRepository = productRepository;
        this.printfulService = printfulService;
        this.imageStorageService = imageStorageService;
    }

    @Transactional
    public void processOne(Long productId) {
        Product product = productRepository.findById(productId).orElse(null);
        if (product == null) {
            log.warn("ProductGenerationRunner : produit {} introuvable, ignoré", productId);
            return;
        }

        try {
            generate(product);
            product.setGenerationStatus(GenerationStatus.READY);
            product.setGenerationError(null);
        } catch (RuntimeException e) {
            log.error("ProductGenerationRunner : échec de génération du produit {} ({})",
                    productId, product.getName(), e);
            product.setGenerationStatus(GenerationStatus.FAILED);
            product.setGenerationError(e.getMessage());
        }

        productRepository.save(product);
    }

    private void generate(Product product) {
        CatalogProductDetailResponse catalogProduct =
                printfulService.getCatalogProduct(product.getPrintfulCatalogProductId());

        for (ProductVariant variant : product.getVariants()) {
            BigDecimal cost = findCatalogCost(catalogProduct, variant.getPrintfulCatalogVariantId());
            variant.setProductionCost(cost);
            variant.setPrice(cost.multiply(product.getMarkupMultiplier()).setScale(2, RoundingMode.HALF_UP));
        }

        List<SyncVariantPayload> syncVariants = product.getVariants().stream()
                .map(variant -> new SyncVariantPayload(
                        variant.getPrintfulCatalogVariantId(),
                        variant.getPrice().toPlainString(),
                        List.of(new SyncVariantFilePayload(SYNC_VARIANT_FILE_TYPE, product.getDesignImageUrl()))
                ))
                .toList();

        SyncProductDetailResponse syncProduct = printfulService.createSyncProduct(product.getName(), syncVariants);
        product.setPrintfulSyncProductId(syncProduct.syncProduct().id());

        for (ProductVariant variant : product.getVariants()) {
            variant.setPrintfulSyncVariantId(findSyncVariantId(syncProduct, variant.getPrintfulCatalogVariantId()));
        }

        // Un seul mockup pour tout le produit : la couleur (pas la taille) change le visuel, et
        // toutes les tailles d'un même produit partagent ici la même couleur.
        ProductVariant representative = product.getVariants().get(0);
        String mockupUrl = generateMockupUrl(
                product.getPrintfulCatalogProductId(), representative.getPrintfulCatalogVariantId(),
                product.getDesignImageUrl(), product.getMockupPlacement());
        product.getVariants().forEach(variant -> variant.setMockupUrl(mockupUrl));
    }

    private BigDecimal findCatalogCost(CatalogProductDetailResponse catalogProduct, long catalogVariantId) {
        return catalogProduct.variants().stream()
                .filter(v -> v.id() == catalogVariantId)
                .findFirst()
                .map(CatalogVariant::price)
                .map(BigDecimal::new)
                .orElseThrow(() -> new IllegalStateException(
                        "Variant catalogue introuvable (id=" + catalogVariantId + ")"));
    }

    private long findSyncVariantId(SyncProductDetailResponse syncProduct, long catalogVariantId) {
        return syncProduct.syncVariants().stream()
                .filter(sv -> sv.variantId() == catalogVariantId)
                .findFirst()
                .map(SyncVariant::id)
                .orElseThrow(() -> new IllegalStateException(
                        "Printful n'a renvoyé aucune sync variant pour le catalog variant " + catalogVariantId));
    }

    private String generateMockupUrl(long catalogProductId, long catalogVariantId, String designImageUrl,
                                      String placement) {
        GenerateMockupRequest request = new GenerateMockupRequest(
                catalogProductId, catalogVariantId, designImageUrl, placement);

        MockupTaskStatusResult result = printfulService.generateMockup(request);
        String printfulTemporaryUrl = result.mockups().stream()
                .findFirst()
                .map(MockupItem::mockupUrl)
                .orElseThrow(() -> new IllegalStateException(
                        "Printful n'a renvoyé aucun mockup pour ce produit"));

        // L'URL renvoyée par Printful expire sous 24-72h (non documenté de façon cohérente côté
        // Printful) -- on la réhéberge immédiatement sur R2 pour obtenir une URL stable.
        return imageStorageService.reupload(printfulTemporaryUrl, MOCKUP_KEY_PREFIX);
    }
}
