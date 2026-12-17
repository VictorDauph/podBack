package com.pod.back.printful;

import com.pod.back.printful.dto.CatalogProductDetailResponse;
import com.pod.back.printful.dto.CreateMockupTaskRequest;
import com.pod.back.printful.dto.CreateOrderRequest;
import com.pod.back.printful.dto.CreateSyncProductRequest;
import com.pod.back.printful.dto.GenerateMockupRequest;
import com.pod.back.printful.dto.MockupFileRequest;
import com.pod.back.printful.dto.MockupPosition;
import com.pod.back.printful.dto.MockupTaskCreationResult;
import com.pod.back.printful.dto.MockupTaskStatusResult;
import com.pod.back.printful.dto.PrintfulOrderRequestBody;
import com.pod.back.printful.dto.PrintfulOrderResponse;
import com.pod.back.printful.dto.PrintfulPrintfile;
import com.pod.back.printful.dto.PrintfulPrintfilesResult;
import com.pod.back.printful.dto.ShippingRate;
import com.pod.back.printful.dto.ShippingRatesRequest;
import com.pod.back.printful.dto.SyncProductDetailResponse;
import com.pod.back.printful.dto.SyncProductPayload;
import com.pod.back.printful.dto.SyncProductSummary;
import com.pod.back.printful.dto.SyncVariant;
import com.pod.back.printful.dto.SyncVariantPayload;
import com.pod.back.printful.dto.UpdateSyncVariantRequest;
import com.pod.back.printful.exception.PrintfulApiException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Objects;

@Service
public class PrintfulService {

    private static final int MAX_POLL_ATTEMPTS = 15;
    private static final Duration POLL_INTERVAL = Duration.ofSeconds(2);

    private final PrintfulClient printfulClient;
    private final PrintfulRateLimiter rateLimiter;

    public PrintfulService(PrintfulClient printfulClient, PrintfulRateLimiter rateLimiter) {
        this.printfulClient = printfulClient;
        this.rateLimiter = rateLimiter;
    }

    public List<SyncProductSummary> listSyncProducts() {
        return printfulClient.getList("/store/products", SyncProductSummary.class);
    }

    public SyncProductDetailResponse getSyncProduct(long syncProductId) {
        return printfulClient.get("/store/products/" + syncProductId, SyncProductDetailResponse.class);
    }

    // Catalogue Printful (pas un store product) : sert à lire le coût de production courant de
    // chaque variant, pour calculer un prix de vente à jour plutôt que de le figer en dur
    // (ProductGenerationRunner, ProductPricingScheduler).
    public CatalogProductDetailResponse getCatalogProduct(long catalogProductId) {
        return printfulClient.get("/products/" + catalogProductId, CatalogProductDetailResponse.class);
    }

    // Crée un sync product (POST /store/products) avec ses sync variants en un seul appel.
    // La réponse Printful ne contient que le sync_product créé, pas les sync_variants (confirmé
    // dans la doc officielle) -- on rappelle donc GET /store/products/{id} pour récupérer leurs
    // ids (nécessaires à la commande) et pouvoir les rattacher au bon catalog variant via
    // SyncVariant.variantId().
    public SyncProductDetailResponse createSyncProduct(String name, List<SyncVariantPayload> syncVariants) {
        rateLimiter.acquire();
        CreateSyncProductRequest request = new CreateSyncProductRequest(
                new SyncProductPayload(name, null), syncVariants);
        SyncProductSummary created = printfulClient.post("/store/products", request, SyncProductSummary.class);
        return getSyncProduct(created.id());
    }

    // Mise à jour partielle (PUT /store/variants/{id}, doc officielle) : ne touche qu'au prix de
    // vente côté Printful (dashboard/facture), sans recréer le sync product ni toucher aux
    // fichiers. Utilisé par ProductPricingScheduler quand le prix recalculé change.
    public void updateSyncVariantPrice(long syncVariantId, BigDecimal retailPrice) {
        rateLimiter.acquire();
        printfulClient.put("/store/variants/" + syncVariantId,
                new UpdateSyncVariantRequest(retailPrice.toPlainString()), SyncVariant.class);
    }

    public PrintfulOrderResponse createOrder(CreateOrderRequest request) {
        PrintfulOrderRequestBody body = new PrintfulOrderRequestBody(
                request.recipient(),
                request.items(),
                request.externalId(),
                request.shipping()
        );
        String uri = request.confirm() ? "/orders?confirm=1" : "/orders";
        return printfulClient.post(uri, body, PrintfulOrderResponse.class);
    }

    // Tarifs de livraison disponibles pour un panier (variants catalogue) et une adresse, sans
    // rien créer chez Printful. Liste vide si Printful ne livre pas cette destination.
    public List<ShippingRate> getShippingRates(ShippingRatesRequest request) {
        return printfulClient.postList("/shipping/rates", request, ShippingRate.class);
    }

    // Produit un mockup à partir du catalogue Printful (pas un store product) : trouve
    // automatiquement les dimensions du printfile pour le variant/placement demandés, crée la
    // tâche de génération (asynchrone côté Printful) puis attend le résultat en bloquant.
    public MockupTaskStatusResult generateMockup(GenerateMockupRequest request) {
        String placement = request.placement() == null || request.placement().isBlank()
                ? "front"
                : request.placement();

        PrintfulPrintfilesResult printfiles = printfulClient.get(
                "/mockup-generator/printfiles/" + request.productId(), PrintfulPrintfilesResult.class);

        Long printfileId = printfiles.variantPrintfiles().stream()
                .filter(vp -> vp.variantId() == request.variantId())
                .map(vp -> vp.placements().get(placement))
                .filter(Objects::nonNull)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        "Aucun printfile pour le variant " + request.variantId() + " et le placement \"" + placement + "\""));

        //dimensions du printfile
        PrintfulPrintfile printfile = printfiles.printfiles().stream()
                .filter(pf -> pf.printfileId() == printfileId)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Printfile " + printfileId + " introuvable"));

        MockupPosition position = new MockupPosition(
                printfile.width(), printfile.height(), printfile.width(), printfile.height(), 0, 0);

        CreateMockupTaskRequest taskRequest = new CreateMockupTaskRequest(
                List.of(request.variantId()),
                List.of(new MockupFileRequest(placement, request.imageUrl(), position))
        );

        MockupTaskCreationResult created = printfulClient.post(
                "/mockup-generator/create-task/" + request.productId(), taskRequest, MockupTaskCreationResult.class);

        return pollUntilDone(created.taskKey());
    }

    private MockupTaskStatusResult pollUntilDone(String taskKey) {
        for (int attempt = 0; attempt < MAX_POLL_ATTEMPTS; attempt++) {
            MockupTaskStatusResult result = printfulClient.get(
                    "/mockup-generator/task?task_key=" + taskKey, MockupTaskStatusResult.class);
            if (!"pending".equals(result.status())) {
                return result;
            }
            sleep();
        }
        throw new PrintfulApiException(504, null,
                "Délai dépassé en attendant la génération du mockup (task_key=" + taskKey + ")");
    }

    private void sleep() {
        try {
            Thread.sleep(POLL_INTERVAL.toMillis());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrompu en attendant le mockup Printful", e);
        }
    }
}
