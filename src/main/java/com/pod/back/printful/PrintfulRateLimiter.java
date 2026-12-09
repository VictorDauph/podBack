package com.pod.back.printful;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;

// Limite proactive sur les appels de création/modification de sync product (POST
// /store/products, PUT /store/variants/{id}) -- Printful documente une limite de 10
// requêtes/60s spécifiquement sur ce groupe d'endpoints (distincte de la limite générale de
// 120/60s par store). On se cale sur 9/60s pour garder une marge de sécurité.
//
// Bean singleton partagé entre ProductGenerationWorker (traitement à la demande, en arrière-plan)
// et ProductPricingScheduler (job horaire) : les deux tapent le même quota Printful, donc le même
// compteur doit être partagé entre les deux plutôt qu'un sleep fixe indépendant dans chacun.
@Component
public class PrintfulRateLimiter {

    private static final int MAX_CALLS_PER_WINDOW = 9;
    private static final Duration WINDOW = Duration.ofSeconds(60);

    private final Deque<Instant> recentCalls = new ArrayDeque<>();

    // Bloque (sleep) si besoin jusqu'à ce qu'un appel soit à nouveau autorisé, puis l'enregistre.
    // À appeler uniquement depuis un thread où bloquer est sans conséquence (pas une requête HTTP).
    public synchronized void acquire() {
        Instant now = Instant.now();
        evictOldCalls(now);

        if (recentCalls.size() >= MAX_CALLS_PER_WINDOW) {
            Instant oldestInWindow = recentCalls.peekFirst();
            Duration waitTime = Duration.between(now, oldestInWindow.plus(WINDOW));
            if (!waitTime.isNegative()) {
                sleep(waitTime);
            }
            evictOldCalls(Instant.now());
        }

        recentCalls.addLast(Instant.now());
    }

    private void evictOldCalls(Instant now) {
        while (!recentCalls.isEmpty() && Duration.between(recentCalls.peekFirst(), now).compareTo(WINDOW) >= 0) {
            recentCalls.pollFirst();
        }
    }

    private void sleep(Duration duration) {
        try {
            Thread.sleep(duration.toMillis());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrompu en attendant la limite de requêtes Printful", e);
        }
    }
}
