package com.agregator.extract;

import com.agregator.model.CultureSpending;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

/**
 * Klient Eurostatu: krajowe wydatki gospodarstw na uslugi kulturalne (CP096: m.in. kina,
 * teatry, koncerty, muzea). Zbior nama_10_cp18 nie obejmuje krajow spoza UE/EFTA
 * (np. US, GB) – dla nich wynik jest pusty.
 */
public class EurostatClient implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(EurostatClient.class);
    private static final String BASE_URL =
            "https://ec.europa.eu/eurostat/api/dissemination/statistics/1.0/data";

    private static final String NOMINAL = "CP_MEUR";
    private static final String REAL    = "CLV20_MEUR";
    private static final String CULTURE = "CP096";
    private static final String TOTAL   = "TOTAL";

    /** Kody Eurostatu inne niz ISO. */
    private static final Map<String, String> ISO_TO_GEO =
            Map.of("GR", "EL", "GB", "UK", "EU", "EU27_2020", "XC", "EA20");

    private final String baseUrl;
    private final ApiHttpClient http;

    public EurostatClient() {
        this(BASE_URL, new ApiHttpClient(1));
    }

    EurostatClient(String baseUrl, ApiHttpClient http) {
        this.baseUrl = baseUrl;
        this.http = http;
    }

    public CompletableFuture<List<CultureSpending>> fetchAsync(Collection<String> countryCodes,
                                                               int startYear, int endYear) {
        // geo -> kod ISO; pomijamy agregaty World Bank (np. WLD)
        Map<String, String> geoToIso = countryCodes.stream().distinct()
                .filter(c -> c.length() == 2)
                .collect(Collectors.toMap(c -> ISO_TO_GEO.getOrDefault(c, c), c -> c));
        if (geoToIso.isEmpty()) return CompletableFuture.completedFuture(List.of());

        String url = baseUrl + "/nama_10_cp18?format=JSON&unit=" + NOMINAL + "&unit=" + REAL
                + "&coicop18=" + CULTURE + "&coicop18=" + TOTAL
                + "&sinceTimePeriod=" + startYear + "&untilTimePeriod=" + endYear
                + geoToIso.keySet().stream().map(g -> "&geo=" + g).collect(Collectors.joining());

        return http.getJson(url).thenApply(root -> parse(root, geoToIso));
    }

    private List<CultureSpending> parse(JsonNode root, Map<String, String> geoToIso) {
        if (!root.path("value").isObject() && !root.path("value").isArray()) {
            throw new IllegalStateException("Eurostat: nieoczekiwany format odpowiedzi");
        }
        Map<String, BigDecimal> values = readJsonStat(root);

        List<CultureSpending> result = new ArrayList<>();
        geoToIso.forEach((geo, iso) -> {
            boolean any = false;
            for (String time : keys(root, "time")) {
                BigDecimal nominal = values.get(key(NOMINAL, CULTURE, geo, time));
                BigDecimal real    = values.get(key(REAL, CULTURE, geo, time));
                BigDecimal total   = values.get(key(NOMINAL, TOTAL, geo, time));
                if (nominal != null || real != null) {
                    result.add(new CultureSpending(iso, Integer.parseInt(time), nominal, real, total));
                    any = true;
                }
            }
            if (!any) {
                log.warn("[Eurostat] Brak danych o wydatkach na kulture dla kraju {}", iso);
            }
        });
        log.info("[Eurostat] Pobrano {} rekordow wydatkow na kulture", result.size());
        return result;
    }

    /** JSON-stat: plaska tablica wartosci, ostatni wymiar zmienia sie najszybciej. */
    private Map<String, BigDecimal> readJsonStat(JsonNode root) {
        Map<String, BigDecimal> result = new HashMap<>();
        List<String> dims = new ArrayList<>();
        root.path("id").forEach(n -> dims.add(n.asText()));
        List<List<String>> codes = dims.stream().map(d -> keys(root, d)).toList();

        root.path("value").fields().forEachRemaining(e -> {
            if (!e.getValue().isNumber()) return;
            Map<String, String> at = new HashMap<>();
            int index = Integer.parseInt(e.getKey());
            for (int d = dims.size() - 1; d >= 0; d--) {
                int size = codes.get(d).size();
                at.put(dims.get(d), codes.get(d).get(index % size));
                index /= size;
            }
            result.put(key(at.get("unit"), at.get("coicop18"), at.get("geo"), at.get("time")),
                    e.getValue().decimalValue());
        });
        return result;
    }

    /** Kody wymiaru w kolejnosci ich indeksow. */
    private static List<String> keys(JsonNode root, String dim) {
        JsonNode index = root.path("dimension").path(dim).path("category").path("index");
        String[] ordered = new String[index.size()];
        index.fields().forEachRemaining(e -> ordered[e.getValue().asInt()] = e.getKey());
        return List.of(ordered);
    }

    private static String key(String unit, String coicop, String geo, String time) {
        return unit + "|" + coicop + "|" + geo + "|" + time;
    }

    @Override
    public void close() {
        http.close();
    }
}
