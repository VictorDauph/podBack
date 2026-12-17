package com.pod.back.printful;

import com.pod.back.printful.config.PrintfulJsonMapperFactory;
import com.pod.back.printful.dto.PrintfulEnvelope;
import com.pod.back.printful.exception.PrintfulApiException;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.time.Duration;
import java.util.List;

// Wrapper HTTP bas niveau : exécute les appels via le RestClient dédié Printful, déballe
// l'enveloppe {code, result, error} et traduit toute erreur HTTP en PrintfulApiException.
// Aucune logique métier ici : voir PrintfulService pour l'orchestration.
@Component
public class PrintfulClient {

    private final RestClient restClient;
    private final JsonMapper printfulJsonMapper = PrintfulJsonMapperFactory.create();

    public PrintfulClient(RestClient printfulRestClient) {
        this.restClient = printfulRestClient;
    }

    public <T> T get(String uri, Class<T> resultType) {
        return withRetryOn429(() -> {
            PrintfulEnvelope<T> envelope = restClient.get()
                    .uri(uri)
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, this::handleError)
                    .body(envelopeOf(resultType));
            return envelope != null ? envelope.result() : null;
        });
    }

    public <T> List<T> getList(String uri, Class<T> elementType) {
        ParameterizedTypeReference<PrintfulEnvelope<List<T>>> type =
                ParameterizedTypeReference.forType(envelopeOfListType(elementType));
        return withRetryOn429(() -> {
            PrintfulEnvelope<List<T>> envelope = restClient.get()
                    .uri(uri)
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, this::handleError)
                    .body(type);
            return envelope != null && envelope.result() != null ? envelope.result() : List.of();
        });
    }

    public <T> T post(String uri, Object body, Class<T> resultType) {
        return withRetryOn429(() -> {
            PrintfulEnvelope<T> envelope = restClient.post()
                    .uri(uri)
                    .body(body)
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, this::handleError)
                    .body(envelopeOf(resultType));
            return envelope != null ? envelope.result() : null;
        });
    }

    // Pour les endpoints POST dont le result est un tableau (ex: /shipping/rates).
    public <T> List<T> postList(String uri, Object body, Class<T> elementType) {
        ParameterizedTypeReference<PrintfulEnvelope<List<T>>> type =
                ParameterizedTypeReference.forType(envelopeOfListType(elementType));
        return withRetryOn429(() -> {
            PrintfulEnvelope<List<T>> envelope = restClient.post()
                    .uri(uri)
                    .body(body)
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, this::handleError)
                    .body(type);
            System.out.println(envelope);
            return envelope != null && envelope.result() != null ? envelope.result() : List.of();
        });
    }

    public <T> T put(String uri, Object body, Class<T> resultType) {
        return withRetryOn429(() -> {
            PrintfulEnvelope<T> envelope = restClient.put()
                    .uri(uri)
                    .body(body)
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, this::handleError)
                    .body(envelopeOf(resultType));
            return envelope != null ? envelope.result() : null;
        });
    }

    // Une seule retentative, en attendant exactement le Retry-After renvoyé par Printful (borné
    // pour ne pas bloquer indéfiniment un appel si Printful renvoie une valeur aberrante). Si ça
    // échoue encore après ça, l'appelant reçoit l'erreur normalement.
    private static final int MAX_RETRY_AFTER_WAIT_SECONDS = 120;

    private <T> T withRetryOn429(java.util.function.Supplier<T> call) {
        try {
            return call.get();
        } catch (PrintfulApiException e) {
            if (e.getHttpStatus() != 429 || e.getRetryAfterSeconds() == null) {
                throw e;
            }
            long waitSeconds = Math.min(e.getRetryAfterSeconds(), MAX_RETRY_AFTER_WAIT_SECONDS);
            try {
                Thread.sleep(Duration.ofSeconds(waitSeconds).toMillis());
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw e;
            }
            return call.get();
        }
    }

    private void handleError(org.springframework.http.HttpRequest req, ClientHttpResponse response) throws java.io.IOException {
        String body;
        try (var in = response.getBody()) {
            body = new String(in.readAllBytes());
        }
        Integer printfulCode = null;
        String message = response.getStatusText();
        try {
            PrintfulEnvelope<?> envelope = printfulJsonMapper.readValue(body, PrintfulEnvelope.class);
            printfulCode = envelope.code();
            if (envelope.error() != null && envelope.error().message() != null) {
                message = envelope.error().message();
            }
        } catch (Exception ignored) {
            if (!body.isBlank()) {
                message = body;
            }
        }

        Integer retryAfterSeconds = null;
        String retryAfterHeader = response.getHeaders().getFirst("Retry-After");
        if (retryAfterHeader != null) {
            try {
                retryAfterSeconds = Integer.parseInt(retryAfterHeader.trim());
            } catch (NumberFormatException ignored) {
                // Retry-After peut aussi être une date HTTP plutôt qu'un nombre de secondes --
                // cas rare chez Printful, on ignore simplement (pas de retentative automatique).
            }
        }

        throw new PrintfulApiException(response.getStatusCode().value(), printfulCode, message, retryAfterSeconds);
    }

    private <T> ParameterizedTypeReference<PrintfulEnvelope<T>> envelopeOf(Class<T> resultType) {
        Type type = new ParameterizedType() {
            @Override
            public Type[] getActualTypeArguments() {
                return new Type[]{resultType};
            }

            @Override
            public Type getRawType() {
                return PrintfulEnvelope.class;
            }

            @Override
            public Type getOwnerType() {
                return null;
            }
        };
        return ParameterizedTypeReference.forType(type);
    }

    private <T> Type envelopeOfListType(Class<T> elementType) {
        Type listType = new ParameterizedType() {
            @Override
            public Type[] getActualTypeArguments() {
                return new Type[]{elementType};
            }

            @Override
            public Type getRawType() {
                return List.class;
            }

            @Override
            public Type getOwnerType() {
                return null;
            }
        };
        return new ParameterizedType() {
            @Override
            public Type[] getActualTypeArguments() {
                return new Type[]{listType};
            }

            @Override
            public Type getRawType() {
                return PrintfulEnvelope.class;
            }

            @Override
            public Type getOwnerType() {
                return null;
            }
        };
    }
}
