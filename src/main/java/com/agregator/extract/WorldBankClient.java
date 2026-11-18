package com.agregator.extract;

import com.agregator.model.MacroIndicator;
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
import java.util.concurrent.CompletableFuture;

/**
 * Klient HTTP do World Bank Open Data API v2.
 * Pobiera wskazniki makroekonomiczne (inflacja, bezrobocie, PKB) dla podanego kraju.
 *
 * Dokumentacja API: https://datahelpdesk.worldbank.org/knowledgebase/articles/889392
 *
 * Przykladowy URL:
 *   https://api.worldbank.org/v2/country/PL/indicator/FP.CPI.TOTL.ZG?format=json&mrv=20
 *
 * Format odpowiedzi JSON:
 *   [ { metadane... }, [ { date: "2023", value: 11.5 }, ... ] ]
 *
 * Etap 2 – warstwa Extract, wielowatkowosc z CompletableFuture.
 */
public class WorldBankClient {

    private static final Logger log = LoggerFactory.getLogger(WorldBankClient.class);

    // Kody wskaznikow World Bank
    private static final String INDICATOR_INFLATION    = "FP.CPI.TOTL.ZG";   // CPI inflation %
    private static final String INDICATOR_UNEMPLOYMENT = "SL.UEM.TOTL.ZS";   // Unemployment %
    private static final String INDICATOR_GDP_GROWTH   = "NY.GDP.MKTP.KD.ZG"; // Real GDP growth %

    private static final String BASE_URL = "https://api.worldbank.org/v2";

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final String countryCode;     // np. "PL" dla Polski
    private final int mostRecentValues;   // ile lat wstecz pobierac

    public WorldBankClient(String countryCode, int mostRecentValues) {
        this.countryCode = countryCode;
        this.mostRecentValues = mostRecentValues;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
        this.objectMapper = new ObjectMapper();
    }

    /**
     * Pobiera wszystkie 3 wskazniki makro rownolegle (CompletableFuture).
     * Zadne z zadan nie blokuje watku glownego.
     *
     * @return CompletableFuture z lista MacroIndicator (posortowana malejaco po roku)
     */
    public CompletableFuture<List<MacroIndicator>> fetchAllIndicatorsAsync() {
        log.info("[WorldBank] Start pobierania dla kraju={}, mrv={}", countryCode, mostRecentValues);

        // 3 rownolegle zapytania HTTP
        CompletableFuture<List<YearValue>> inflFuture  = fetchIndicatorAsync(INDICATOR_INFLATION);
        CompletableFuture<List<YearValue>> unempFuture = fetchIndicatorAsync(INDICATOR_UNEMPLOYMENT);
        CompletableFuture<List<YearValue>> gdpFuture   = fetchIndicatorAsync(INDICATOR_GDP_GROWTH);

        // Lacze wyniki dopiero gdy wszystkie sa gotowe
        return CompletableFuture.allOf(inflFuture, unempFuture, gdpFuture)
                .thenApply(v -> mergeIntoRecords(
                        inflFuture.join(),
                        unempFuture.join(),
                        gdpFuture.join()))
                .exceptionally(ex -> {
                    log.error("[WorldBank] Blad podczas pobierania danych: {}", ex.getMessage());
                    return new ArrayList<>();
                });
    }

    // ----------------------------------------------------------------
    // Metody pomocnicze – prywatne
    // ----------------------------------------------------------------

    /**
     * Pobiera jeden wskaznik jako liste par (rok, wartosc).
     */
    private CompletableFuture<List<YearValue>> fetchIndicatorAsync(String indicatorCode) {
        String url = String.format(
                "%s/country/%s/indicator/%s?format=json&mrv=%d",
                BASE_URL, countryCode, indicatorCode, mostRecentValues);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(15))
                .GET()
                .build();

        log.debug("[WorldBank] GET wskaznik={} url={}", indicatorCode, url);

        return httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                .thenApply(response -> {
                    int status = response.statusCode();
                    if (status == 404) {
                        log.warn("[WorldBank] HTTP 404 – wskaznik nieznany: {}", indicatorCode);
                        return new ArrayList<YearValue>();
                    }
                    if (status != 200) {
                        log.warn("[WorldBank] HTTP {} dla wskaznika: {}", status, indicatorCode);
                        return new ArrayList<YearValue>();
                    }
                    return parseValues(response.body(), indicatorCode);
                })
                .exceptionally(ex -> {
                    log.error("[WorldBank] Blad sieci dla {}: {}", indicatorCode, ex.getMessage());
                    return new ArrayList<>();
                });
    }

    /**
     * Parsuje JSON World Bank API do listy par (rok, wartosc).
     * Format: [ metadane, [ {date:"2023", value:11.5}, ... ] ]
     */
    private List<YearValue> parseValues(String json, String indicatorCode) {
        List<YearValue> result = new ArrayList<>();
        try {
            JsonNode root = objectMapper.readTree(json);
            if (!root.isArray() || root.size() < 2) return result;

            JsonNode dataArray = root.get(1);
            for (JsonNode entry : dataArray) {
                String dateStr  = entry.path("date").asText(null);
                JsonNode valNode = entry.path("value");

                Integer year  = dateStr != null ? Integer.parseInt(dateStr.trim()) : null;
                Double  value = (!valNode.isNull() && year != null) ? valNode.asDouble() : null;
                result.add(new YearValue(year, value));
            }
        } catch (Exception e) {
            log.error("[WorldBank] Blad parsowania JSON dla {}: {}", indicatorCode, e.getMessage());
        }
        return result;
    }

    /**
     * Scala trzy listy YearValue w liste MacroIndicator, dopasowujac po roku.
     */
    private List<MacroIndicator> mergeIntoRecords(
            List<YearValue> inflList,
            List<YearValue> unempList,
            List<YearValue> gdpList) {

        // Budujemy mapy rok -> wartosc dla kazdego wskaznika
        java.util.Map<Integer, Double> inflMap  = toMap(inflList);
        java.util.Map<Integer, Double> unempMap = toMap(unempList);
        java.util.Map<Integer, Double> gdpMap   = toMap(gdpList);

        // Zbior wszystkich lat z jakiejkolwiek listy
        java.util.Set<Integer> allYears = new java.util.TreeSet<>(java.util.Collections.reverseOrder());
        inflList.forEach(yv  -> { if (yv.year != null) allYears.add(yv.year); });
        unempList.forEach(yv -> { if (yv.year != null) allYears.add(yv.year); });
        gdpList.forEach(yv   -> { if (yv.year != null) allYears.add(yv.year); });

        List<MacroIndicator> indicators = new ArrayList<>();
        for (Integer year : allYears) {
            MacroIndicator m = new MacroIndicator();
            m.setYear(year);
            m.setCountryCode(countryCode);
            m.setInflationRate(toBD(inflMap.get(year)));
            m.setUnemploymentRate(toBD(unempMap.get(year)));
            m.setGdpGrowthRate(toBD(gdpMap.get(year)));
            indicators.add(m);
        }

        log.info("[WorldBank] Sparsowano {} rekordow makro dla kraju={}", indicators.size(), countryCode);
        return indicators;
    }

    private java.util.Map<Integer, Double> toMap(List<YearValue> list) {
        java.util.Map<Integer, Double> map = new java.util.HashMap<>();
        for (YearValue yv : list) {
            if (yv.year != null) map.put(yv.year, yv.value);
        }
        return map;
    }

    private BigDecimal toBD(Double value) {
        return value != null ? BigDecimal.valueOf(value) : null;
    }

    // ----------------------------------------------------------------
    // Prywatna klasa pomocnicza – para (rok, wartosc)
    // ----------------------------------------------------------------

    private static class YearValue {
        final Integer year;
        final Double  value;

        YearValue(Integer year, Double value) {
            this.year  = year;
            this.value = value;
        }
    }
}
