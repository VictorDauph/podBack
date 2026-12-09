package com.pod.back.products;

import com.pod.back.products.dto.CreateProductRequest;
import com.pod.back.products.dto.GenerateProductsRequest;
import com.pod.back.products.dto.ProductResponse;
import com.pod.back.products.dto.UpdateProductRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

// Toutes les actions produit réservées aux ADMIN (voir SecurityConfig : /api/admin/** -> ADMIN).
// Séparé de ProductController qui ne garde que les actions publiques/utilisateur.
@RestController
@RequestMapping("/api/admin/products")
public class AdminProductController {

    private final ProductService productService;

    public AdminProductController(ProductService productService) {
        this.productService = productService;
    }

    @GetMapping
    public ResponseEntity<List<ProductResponse>> listAll() {
        return ResponseEntity.ok(productService.listAll());
    }

    // Renvoie le produit même s'il est désactivé/brouillon (utile pour l'édition), contrairement
    // à ProductController.get() qui est public et filtre sur isAvailable.
    @GetMapping("/{id}")
    public ResponseEntity<ProductResponse> getById(@PathVariable Long id) {
        return ResponseEntity.ok(productService.getByIdForAdmin(id));
    }

    // Crée UN produit choisi à la main (printfulCatalogProductId/tailles/multiplicateur fournis
    // dans la requête) -- même pipeline Printful que /generate, mais pas limité aux 5 templates
    // figés. Pratique pour tester un produit catalogue avant de l'ajouter à ProductTemplates.
    @PostMapping
    public ResponseEntity<ProductResponse> create(@Valid @RequestBody CreateProductRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(productService.create(request));
    }

    // Création automatique : un produit par template (ProductTemplates.ALL) à partir d'un seul
    // design. Répond tout de suite avec les 5 produits en statut PENDING -- les appels Printful
    // (coût, sync product, mockup) tournent en arrière-plan (ProductGenerationWorker) et chaque
    // produit passe à READY (ou FAILED) indépendamment des autres.
    @PostMapping("/generate")
    public ResponseEntity<List<ProductResponse>> generate(@Valid @RequestBody GenerateProductsRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(productService.generateFromDesign(request));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ProductResponse> update(@PathVariable Long id, @Valid @RequestBody UpdateProductRequest request) {
        return ResponseEntity.ok(productService.update(id, request));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        productService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
