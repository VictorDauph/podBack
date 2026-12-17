package com.pod.back.products;

import com.pod.back.entities.Product;
import com.pod.back.entities.ProductVariant;
import com.pod.back.enums.GenerationStatus;
import com.pod.back.exceptions.ResourceNotFoundException;
import com.pod.back.products.ProductTemplates.SizeOption;
import com.pod.back.products.dto.CreateProductRequest;
import com.pod.back.products.dto.GenerateProductsRequest;
import com.pod.back.products.dto.ProductResponse;
import com.pod.back.products.dto.ProductVariantInput;
import com.pod.back.products.dto.UpdateProductRequest;
import com.pod.back.repositories.ProductRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class ProductService {

    private final ProductRepository productRepository;
    private final ProductGenerationWorker generationWorker;

    public ProductService(ProductRepository productRepository, ProductGenerationWorker generationWorker) {
        this.productRepository = productRepository;
        this.generationWorker = generationWorker;
    }

    public List<ProductResponse> listAvailable() {
        return productRepository.findAvailable(LocalDateTime.now(), GenerationStatus.READY).stream()
                .map(ProductResponse::from)
                .toList();
    }

    public ProductResponse getById(Long id) {
        Product product = findOrThrow(id);
        if (!product.isAvailable() || !product.isReady()) {
            // 404 (pas juste filtré du listing) pour ne pas révéler l'existence d'un produit
            // désactivé/brouillon/expiré/en cours de création à un appelant public.
            throw new ResourceNotFoundException("Produit introuvable (id=" + id + ")");
        }
        return ProductResponse.from(product);
    }

    public ProductResponse getByIdForAdmin(Long id) {
        return ProductResponse.from(findOrThrow(id));
    }

    public List<ProductResponse> listAll() {
        return productRepository.findAll().stream()
                .map(ProductResponse::from)
                .toList();
    }

    // Crée UN produit choisi à la main (même pipeline que generateFromDesign, mais pas limité aux
    // 5 templates figés -- utile pour tester un printfulCatalogProductId/des tailles avant de les
    // ajouter à ProductTemplates). Coquille PENDING créée tout de suite, puis
    // ProductGenerationWorker traite le coût/sync product/mockup en arrière-plan, comme pour une
    // génération automatique.
    public ProductResponse create(CreateProductRequest request) {
        List<SizeOption> sizes = request.sizes().stream()
                .map(input -> new SizeOption(input.size(), input.printfulCatalogVariantId()))
                .toList();

        Product product = createShell(
                request.name(), request.description(), request.availableUntil(), request.category(),
                request.printfulCatalogProductId(), request.designImageUrl(), request.mockupPlacement(),
                request.color(), sizes, request.markupMultiplier(), request.includedShipping());

        Product saved = productRepository.save(product);
        generationWorker.processAll(List.of(saved.getId()));

        return ProductResponse.from(saved);
    }

    public ProductResponse update(Long id, UpdateProductRequest request) {
        Product product = findOrThrow(id);
        product.setName(request.name());
        product.setDescription(request.description());
        product.setAvailableUntil(request.availableUntil());
        product.setCategory(request.category());
        product.setPrintfulCatalogProductId(request.printfulCatalogProductId());
        product.setDesignImageUrl(request.designImageUrl());
        product.setMockupPlacement(request.mockupPlacement());

        return ProductResponse.from(productRepository.save(product));
    }

    public void delete(Long id) {
        Product product = findOrThrow(id);
        try {
            productRepository.delete(product);
            productRepository.flush();
        } catch (DataIntegrityViolationException e) {
            throw new IllegalStateException(
                    "Impossible de supprimer un produit référencé par des commandes existantes");
        }
    }

    // Crée tout de suite les 5 "coquilles" (un Product + ses ProductVariant par template, statut
    // PENDING, taille/couleur/catalogVariantId déjà connus mais ni prix ni ids Printful) et répond
    // sans attendre. ProductGenerationWorker traite chacune en arrière-plan, indépendamment des
    // autres : si l'une échoue, les autres restent valides (contrairement à l'ancienne version
    // synchrone où tout partait en rollback local en laissant des sync products orphelins côté
    // Printful).
    //
    // PAS de @Transactional ici volontairement : generationWorker.processAll est @Async et part
    // sur un thread séparé dès son appel -- si cette méthode était transactionnelle, le commit
    // n'aurait lieu qu'à son retour, après le déclenchement du thread async, qui risquerait de
    // lire les lignes avant qu'elles soient visibles en base (constaté : "produit introuvable").
    // Chaque productRepository.save() gère déjà sa propre transaction individuellement.
    public List<ProductResponse> generateFromDesign(GenerateProductsRequest request) {
        List<Product> shells = ProductTemplates.ALL.stream()
                .map(template -> createShell(
                        request.baseName() + " - " + template.category(), request.description(),
                        request.availableUntil(), template.category(), template.printfulCatalogProductId(),
                        request.designImageUrl(), template.mockupPlacement(), template.color(),
                        template.sizes(), template.markupMultiplier(), template.includedShipping()))
                .map(productRepository::save)
                .toList();

        generationWorker.processAll(shells.stream().map(Product::getId).toList());

        return shells.stream().map(ProductResponse::from).toList();
    }

    // Construit la coquille (PENDING, pas encore sauvegardée) commune à create() et
    // generateFromDesign() : un Product + ses ProductVariant par taille, taille/couleur/
    // catalogVariantId déjà connus, prix et ids Printful laissés vides pour
    // ProductGenerationWorker.
    private Product createShell(String name, String description, LocalDateTime availableUntil, String category,
                                 long printfulCatalogProductId, String designImageUrl, String mockupPlacement,
                                 String color, List<SizeOption> sizes, BigDecimal markupMultiplier,
                                 BigDecimal includedShipping) {
        Product product = Product.builder()
                .name(name)
                .description(description)
                .availableUntil(availableUntil)
                .category(category)
                .printfulCatalogProductId(printfulCatalogProductId)
                .designImageUrl(designImageUrl)
                .mockupPlacement(mockupPlacement)
                .markupMultiplier(markupMultiplier)
                .includedShipping(includedShipping)
                .generationStatus(GenerationStatus.PENDING)
                .build();

        List<ProductVariant> variants = sizes.stream()
                .map(sizeOption -> ProductVariant.builder()
                        .product(product)
                        .size(sizeOption.size())
                        .color(color)
                        .printfulCatalogVariantId(sizeOption.printfulCatalogVariantId())
                        .build())
                .toList();
        product.setVariants(variants);

        return product;
    }

    private Product findOrThrow(Long id) {
        return productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Produit introuvable (id=" + id + ")"));
    }
}
