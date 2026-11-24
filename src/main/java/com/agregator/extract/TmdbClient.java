package com.agregator.extract;

import com.agregator.model.MovieData;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.stream.IntStream;

/**
 * Klient HTTP do TMDB API: top N filmow (wg przychodu) dla kazdego roku.
 *
 * Uwaga: przychod z TMDB jest GLOBALNY – nie istnieje w podziale na kraje.
 */
public class TmdbClient implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(TmdbClient.class);
    private static final String BASE_URL = "https://api.themoviedb.org/3";
    private static final int PAGE_SIZE = 20;
    private static final int MAX_CONCURRENT_REQUESTS = 8;

    private final String baseUrl;
    private final String apiKeyParam;
    private final int topN;
    private final ApiHttpClient http;

    public TmdbClient(String apiKey, int topN) {
        this(BASE_URL, apiKey, topN, new ApiHttpClient(MAX_CONCURRENT_REQUESTS));
    }

    TmdbClient(String baseUrl, String apiKey, int topN, ApiHttpClient http) {
        this.baseUrl = baseUrl;
        this.apiKeyParam = "api_key=" + URLEncoder.encode(apiKey, StandardCharsets.UTF_8);
        this.topN = topN;
        this.http = http;
    }

    /** Future konczy sie wyjatkiem, jesli ktoregokolwiek zapytania nie udalo sie wykonac. */
    public CompletableFuture<List<MovieData>> fetchMoviesForYearsAsync(List<Integer> years) {
        log.info("[TMDB] Start pobierania filmow dla {} lat, top {} per rok", years.size(), topN);

        return allOf(years.stream().map(this::fetchMoviesForYearAsync).toList())
                .thenApply(perYear -> {
                    List<MovieData> movies = perYear.stream().flatMap(List::stream).toList();
                    log.info("[TMDB] Pobrano lacznie {} filmow ze wszystkich lat", movies.size());
                    return movies;
                });
    }

    private CompletableFuture<List<MovieData>> fetchMoviesForYearAsync(int year) {
        int pages = (topN + PAGE_SIZE - 1) / PAGE_SIZE;

        // 1. ID top N filmow z discover/movie (20 wynikow na strone)
        List<CompletableFuture<JsonNode>> pageFutures = IntStream.rangeClosed(1, pages)
                .mapToObj(page -> http.getJson(String.format(
                        "%s/discover/movie?%s&sort_by=revenue.desc&primary_release_year=%d&page=%d",
                        baseUrl, apiKeyParam, year, page)))
                .toList();

        // 2. Szczegoly kazdego filmu z /movie/{id} (tylko tam jest pole 'revenue')
        return allOf(pageFutures)
                .thenCompose(responses -> allOf(extractTopMovieIds(responses).stream()
                        .map(id -> fetchMovieDetailsAsync(id, year))
                        .toList()))
                .thenApply(details -> {
                    List<MovieData> movies = details.stream().filter(Objects::nonNull).toList();
                    log.debug("[TMDB] Rok {}: sparsowano {} filmow", year, movies.size());
                    return movies;
                });
    }

    private List<Integer> extractTopMovieIds(List<JsonNode> pages) {
        List<Integer> ids = new ArrayList<>();
        for (JsonNode page : pages) {
            for (JsonNode node : page.path("results")) {
                int id = node.path("id").asInt(0);
                if (id > 0) ids.add(id);
            }
        }
        return ids.stream().distinct().limit(topN).toList();
    }

    private CompletableFuture<MovieData> fetchMovieDetailsAsync(int movieId, int year) {
        return http.getJson(String.format("%s/movie/%d?%s", baseUrl, movieId, apiKeyParam))
                .thenApply(node -> parseMovieDetails(node, year))
                .exceptionally(ex -> {
                    Throwable cause = ex instanceof CompletionException ? ex.getCause() : ex;
                    if (cause instanceof ApiHttpClient.HttpStatusException e && e.status == 404) {
                        log.warn("[TMDB] Film id={} nie istnieje – pomijam", movieId);
                        return null;
                    }
                    throw new CompletionException(cause);
                });
    }

    private MovieData parseMovieDetails(JsonNode node, int year) {
        long revenue = node.path("revenue").asLong(0);
        if (revenue <= 0) {
            return null;
        }
        return new MovieData(
                year,
                node.path("title").asText("Unknown"),
                BigDecimal.valueOf(revenue),
                node.path("id").asInt(),
                node.path("popularity").asDouble(0.0),
                node.path("original_language").asText("en"));
    }

    private static <T> CompletableFuture<List<T>> allOf(List<CompletableFuture<T>> futures) {
        return CompletableFuture.allOf(futures.toArray(new CompletableFuture[0]))
                .thenApply(v -> {
                    List<T> results = new ArrayList<>(futures.size()); // dopuszcza null-e
                    futures.forEach(f -> results.add(f.join()));
                    return results;
                });
    }

    @Override
    public void close() {
        http.close();
    }
}
