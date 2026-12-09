package com.pod.back.products;

import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.util.List;

// Point d'entrée asynchrone appelé par ProductService.generateFromDesign : traite chaque produit
// l'un après l'autre (délégué à ProductGenerationRunner, qui gère sa propre transaction par
// produit) sans bloquer la requête HTTP d'origine. ProductGenerationRunner est un bean distinct
// exprès : un appel de méthode interne à la même instance ne passerait pas par le proxy
// @Transactional de Spring.
@Component
public class ProductGenerationWorker {

    private final ProductGenerationRunner runner;

    public ProductGenerationWorker(ProductGenerationRunner runner) {
        this.runner = runner;
    }

    @Async
    public void processAll(List<Long> productIds) {
        for (Long productId : productIds) {
            runner.processOne(productId);
        }
    }
}
