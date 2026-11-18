package com.agregator.extract;

import com.agregator.model.MovieData;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;

public class TmdbClient {

    private static final Logger log = LoggerFactory.getLogger(TmdbClient.class);
    private static final String BASE_URL = "https://api.themoviedb.org/3";

    private final String apiKey;
    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final int topN;

    public TmdbClient(String apiKey, int topN) {
        this.apiKey = apiKey;
        this.topN = topN;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .build();
        this.objectMapper = new ObjectMapper();
    }

    public CompletableFuture<List<MovieData>> fetchMoviesForYearsAsync(List<Integer> years) {
        log.info("[TMDB] Start pobierania filmow dla {} lat, top {} per rok", years.size(), topN);

        List<CompletableFuture<List<MovieData>>> futures = years.stream()
                .map(this::fetchMoviesForYearAsync)
                .toList();

        return CompletableFuture.allOf(futures.toArray(new CompletableFuture[0]))
                .thenApply(v -> {
                    List<MovieData> allMovies = new ArrayList<>();
                    futures.forEach(f -> allMovies.addAll(f.join()));
                    log.info("[TMDB] Pobrano lacznie {} filmow ze wszystkich lat", allMovies.size());
                    return allMovies;
                });
    }

    private CompletableFuture<List<MovieData>> fetchMoviesForYearAsync(int year) {
        String url = String.format(
                "%s/discover/movie?api_key=%s&sort_by=revenue.desc&primary_release_year=%d&page=1",
                BASE_URL, apiKey, year);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(20))
                .GET()
                .build();

        log.debug("[TMDB] GET discover/movie rok={}", year);

        return httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                .thenCompose(response -> {
                    int status = response.statusCode();
                    if (status == 401) {
                        log.error("[TMDB] HTTP 401 – nieprawidlowy klucz API! Sprawdz config.properties.");
                        return CompletableFuture.completedFuture(new ArrayList<MovieData>());
                    }
                    if (status != 200) {
                        log.warn("[TMDB] HTTP {} dla roku {}", status, year);
                        return CompletableFuture.completedFuture(new ArrayList<MovieData>());
                    }

                    // 1. Wyciagamy ID top N filmow z discover/movie
                    List<Integer> movieIds = extractTopMovieIds(response.body(), year);

                    // 2. Dla kazdego ID pobieramy szczegoly z /movie/{id} (tam jest pole 'revenue')
                    List<CompletableFuture<MovieData>> detailFutures = movieIds.stream()
                            .map(id -> fetchMovieDetailsAsync(id, year))
                            .toList();

                    return CompletableFuture.allOf(detailFutures.toArray(new CompletableFuture[0]))
                            .thenApply(v -> {
                                List<MovieData> yearMovies = detailFutures.stream()
                                        .map(CompletableFuture::join)
                                        .filter(Objects::nonNull)
                                        .toList();
                                log.debug("[TMDB] Rok {}: sparsowano {} filmow", year, yearMovies.size());
                                return yearMovies;
                            });
                })
                .exceptionally(ex -> {
                    log.error("[TMDB] Blad sieci dla roku {}: {}", year, ex.getMessage());
                    return new ArrayList<>();
                });
    }

    private List<Integer> extractTopMovieIds(String json, int year) {
        List<Integer> ids = new ArrayList<>();
        try {
            JsonNode root = objectMapper.readTree(json);
            JsonNode results = root.path("results");

            if (!results.isArray()) {
                log.warn("[TMDB] Brak pola 'results' dla roku {}", year);
                return ids;
            }

            for (JsonNode node : results) {
                if (ids.size() >= topN) break;
                int id = node.path("id").asInt(0);
                if (id > 0) {
                    ids.add(id);
                }
            }
        } catch (Exception e) {
            log.error("[TMDB] Blad parsowania listy ID dla roku {}: {}", year, e.getMessage());
        }
        return ids;
    }

    private CompletableFuture<MovieData> fetchMovieDetailsAsync(int movieId, int year) {
        String url = String.format("%s/movie/%d?api_key=%s", BASE_URL, movieId, apiKey);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(20))
                .GET()
                .build();

        return httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                .thenApply(response -> {
                    if (response.statusCode() != 200) {
                        log.warn("[TMDB] HTTP {} dla szczegolow filmu id={}", response.statusCode(), movieId);
                        return null;
                    }
                    return parseMovieDetails(response.body(), year);
                })
                .exceptionally(ex -> {
                    log.error("[TMDB] Blad pobierania szczegolow filmu id={}: {}", movieId, ex.getMessage());
                    return null;
                });
    }

    private MovieData parseMovieDetails(String json, int year) {
        try {
            JsonNode node = objectMapper.readTree(json);

            long revenueRaw = node.path("revenue").asLong(0);
            if (revenueRaw <= 0) {
                return null;
            }

            MovieData movie = new MovieData();
            movie.setYear(year);
            movie.setTmdbId(node.path("id").asInt());
            movie.setTitle(node.path("title").asText("Unknown"));
            movie.setRevenueUSD(BigDecimal.valueOf(revenueRaw));
            movie.setPopularity(node.path("popularity").asDouble(0.0));
            movie.setOriginalLanguage(node.path("original_language").asText("en"));

            return movie;
        } catch (Exception e) {
            log.error("[TMDB] Blad parsowania szczegolow filmu: {}", e.getMessage());
            return null;
        }
    }
}