package com.agregator.extract;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.net.ssl.SSLHandshakeException;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Wspolny klient HTTP obu API: ogranicza liczbe rownoleglych zapytan (staly rozmiar puli)
 * i ponawia bledy przejsciowe (siec, HTTP 429, HTTP 5xx).
 *
 * Zapytanie, ktorego nie udalo sie wykonac, konczy sie wyjatkiem – nigdy pusta odpowiedzia,
 * ktora w wynikach wygladalaby jak prawdziwe "0".
 * W logach i wyjatkach nie ma parametrow URL, bo zawieraja klucz API.
 */
class ApiHttpClient implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(ApiHttpClient.class);

    private static final int  MAX_ATTEMPTS = 6;
    private static final long MAX_DELAY_MS = 30_000;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .build();
    private final ExecutorService executor;
    private final long baseDelayMs;

    ApiHttpClient(int maxConcurrentRequests) {
        this(maxConcurrentRequests, 500);
    }

    ApiHttpClient(int maxConcurrentRequests, long baseDelayMs) {
        this.baseDelayMs = baseDelayMs;
        this.executor = Executors.newFixedThreadPool(maxConcurrentRequests, r -> {
            Thread t = new Thread(r, "api-http");
            t.setDaemon(true);
            return t;
        });
    }

    CompletableFuture<JsonNode> getJson(String url) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return getWithRetry(URI.create(url));
            } catch (IOException e) {
                throw new CompletionException(e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new CompletionException(e);
            }
        }, executor);
    }

    private JsonNode getWithRetry(URI uri) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(30))
                .GET()
                .build();

        for (int attempt = 1; ; attempt++) {
            IOException error;
            long retryAfterMs = 0;
            try {
                HttpResponse<String> response =
                        httpClient.send(request, HttpResponse.BodyHandlers.ofString());
                int status = response.statusCode();
                if (status == 200) {
                    return objectMapper.readTree(response.body());
                }
                error = new HttpStatusException(status, uri.getPath());
                if (status != 429 && status < 500) {
                    throw error; // np. 401/404 – ponawianie nic nie da
                }
                retryAfterMs = parseRetryAfter(response);
            } catch (SSLHandshakeException e) {
                throw new IOException("Certyfikat " + uri.getHost() + " nie jest zaufany dla Javy "
                        + System.getProperty("java.version")
                        + " – zaktualizuj JDK (patrz README, 'Wymagania')", e);
            } catch (HttpStatusException e) {
                throw e;
            } catch (IOException e) {
                error = e;
            }

            if (attempt == MAX_ATTEMPTS) {
                throw new IOException("Nieudane zapytanie " + uri.getPath() + " po "
                        + MAX_ATTEMPTS + " probach: " + error.getMessage(), error);
            }
            long delay = Math.min(MAX_DELAY_MS,
                    Math.max(retryAfterMs, baseDelayMs << (attempt - 1)));
            log.debug("[HTTP] {} – {}; proba {}/{}, czekam {} ms",
                    uri.getPath(), error.getMessage(), attempt, MAX_ATTEMPTS, delay);
            Thread.sleep(delay);
        }
    }

    private static long parseRetryAfter(HttpResponse<?> response) {
        try {
            return response.headers().firstValue("Retry-After")
                    .map(v -> Long.parseLong(v.trim()) * 1000)
                    .orElse(0L);
        } catch (NumberFormatException e) {
            return 0; // Retry-After w formacie daty – wystarczy backoff
        }
    }

    @Override
    public void close() {
        executor.shutdownNow();
    }

    /** Odpowiedz HTTP z kodem innym niz 200. */
    static class HttpStatusException extends IOException {
        final int status;

        HttpStatusException(int status, String path) {
            super("HTTP " + status + " dla " + path);
            this.status = status;
        }
    }
}
