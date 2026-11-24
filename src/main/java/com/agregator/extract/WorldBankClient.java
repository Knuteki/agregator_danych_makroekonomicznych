package com.agregator.extract;

import com.agregator.model.MacroIndicator;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;

/**
 * Klient HTTP do World Bank Open Data API v2.
 * Pobiera wskazniki makroekonomiczne (inflacja, bezrobocie, PKB) dla listy krajow.
 *
 * Dokumentacja API: https://datahelpdesk.worldbank.org/knowledgebase/articles/889392
 *
 * Jedno zapytanie na wskaznik obejmuje wszystkie kraje i caly zakres lat:
 *   https://api.worldbank.org/v2/country/PL;US/indicator/FP.CPI.TOTL.ZG?format=json&date=2010:2024
 *
 * Format odpowiedzi JSON:
 *   [ { metadane }, [ { country: {id: "PL"}, date: "2023", value: 11.5 }, ... ] ]
 */
public class WorldBankClient implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(WorldBankClient.class);

    private static final String INDICATOR_INFLATION    = "FP.CPI.TOTL.ZG";    // CPI inflation %
    private static final String INDICATOR_UNEMPLOYMENT = "SL.UEM.TOTL.ZS";    // Unemployment %
    private static final String INDICATOR_GDP_GROWTH   = "NY.GDP.MKTP.KD.ZG"; // Real GDP growth %

    private static final String INDICATOR_GDP_PC       = "NY.GDP.PCAP.KD.ZG"; // Real GDP per capita growth %
    private static final String INDICATOR_CONSUMPTION  = "NE.CON.PRVT.PC.KD.ZG"; // Real consumption per capita growth %
    private static final String INDICATOR_POPULATION   = "SP.POP.TOTL";
    private static final String INDICATOR_CPI_INDEX    = "FP.CPI.TOTL";       // CPI, 2010 = 100

    private static final String BASE_URL = "https://api.worldbank.org/v2";
    private static final int PER_PAGE = 20_000;

    private final String baseUrl;
    private final List<String> countryCodes;
    private final int startYear;
    private final int endYear;
    private final ApiHttpClient http;

    public WorldBankClient(List<String> countryCodes, int startYear, int endYear) {
        this(BASE_URL, countryCodes, startYear, endYear, new ApiHttpClient(3));
    }

    WorldBankClient(String baseUrl, List<String> countryCodes,
                    int startYear, int endYear, ApiHttpClient http) {
        this.baseUrl = baseUrl;
        this.countryCodes = List.copyOf(countryCodes);
        this.startYear = startYear;
        this.endYear = endYear;
        this.http = http;
    }

    /**
     * Pobiera wszystkie wskazniki rownolegle. Future konczy sie wyjatkiem, jesli
     * ktoregos wskaznika nie udalo sie pobrac.
     *
     * @return rekordy posortowane po kraju i roku; kod kraju pochodzi z odpowiedzi API
     */
    public CompletableFuture<List<MacroIndicator>> fetchAllIndicatorsAsync() {
        log.info("[WorldBank] Start pobierania dla krajow={}, lata {}–{}",
                countryCodes, startYear, endYear);

        CompletableFuture<JsonNode> inflation    = fetchIndicatorAsync(INDICATOR_INFLATION);
        CompletableFuture<JsonNode> unemployment = fetchIndicatorAsync(INDICATOR_UNEMPLOYMENT);
        CompletableFuture<JsonNode> gdp          = fetchIndicatorAsync(INDICATOR_GDP_GROWTH);

        CompletableFuture<JsonNode> gdpPc        = fetchIndicatorAsync(INDICATOR_GDP_PC);
        CompletableFuture<JsonNode> consumption  = fetchIndicatorAsync(INDICATOR_CONSUMPTION);
        CompletableFuture<JsonNode> population   = fetchIndicatorAsync(INDICATOR_POPULATION);

        return CompletableFuture.allOf(inflation, unemployment, gdp, gdpPc, consumption, population).thenApply(v -> {
            Map<String, MacroIndicator> records = new HashMap<>();
            Set<String> returnedCodes = new HashSet<>();
            collect(inflation.join(),    records, returnedCodes, MacroIndicator::setInflationRate);
            collect(unemployment.join(), records, returnedCodes, MacroIndicator::setUnemploymentRate);
            collect(gdp.join(),          records, returnedCodes, MacroIndicator::setGdpGrowthRate);
            collect(gdpPc.join(),        records, returnedCodes, MacroIndicator::setGdpPerCapitaGrowth);
            collect(consumption.join(),  records, returnedCodes, MacroIndicator::setConsumptionPerCapitaGrowth);
            collect(population.join(),   records, returnedCodes, MacroIndicator::setPopulation);

            countryCodes.stream()
                    .filter(code -> !returnedCodes.contains(code))
                    .forEach(code -> log.warn(
                            "[WorldBank] Brak danych dla kraju '{}' – sprawdz kod ISO", code));

            List<MacroIndicator> result = new ArrayList<>(records.values());
            result.sort(Comparator.comparing(MacroIndicator::getCountryCode)
                    .thenComparing(MacroIndicator::getYear));
            log.info("[WorldBank] Sparsowano {} rekordow makro", result.size());
            return result;
        });
    }

    /** Indeks CPI USA (2010 = 100) wg roku – do przeliczania kwot w USD na ceny stale. */
    public CompletableFuture<Map<Integer, BigDecimal>> fetchUsCpiAsync() {
        return fetchIndicatorAsync(INDICATOR_CPI_INDEX, "US").thenApply(root -> {
            Map<Integer, BigDecimal> cpi = new HashMap<>();
            for (JsonNode entry : root.path(1)) {
                if (entry.path("value").isNumber()) {
                    cpi.put(entry.path("date").asInt(), entry.path("value").decimalValue());
                }
            }
            return cpi;
        });
    }

    private CompletableFuture<JsonNode> fetchIndicatorAsync(String indicatorCode) {
        return fetchIndicatorAsync(indicatorCode, String.join(";", countryCodes));
    }

    private CompletableFuture<JsonNode> fetchIndicatorAsync(String indicatorCode, String countries) {
        return http.getJson(String.format(
                "%s/country/%s/indicator/%s?format=json&date=%d:%d&per_page=%d",
                baseUrl, countries, indicatorCode,
                startYear, endYear, PER_PAGE));
    }

    /** Dopisuje wartosci jednego wskaznika do rekordow o kluczu kraj + rok. */
    private void collect(JsonNode root, Map<String, MacroIndicator> records,
                         Set<String> returnedCodes,
                         BiConsumer<MacroIndicator, BigDecimal> setter) {
        if (root.size() < 2) {
            // API zwraca blad jako HTTP 200: [ { "message": [ ... ] } ]
            log.warn("[WorldBank] Odpowiedz bez danych: {}",
                    root.path(0).path("message").path(0).path("value").asText("brak opisu"));
            return;
        }
        for (JsonNode entry : root.get(1)) {
            String iso3 = entry.path("countryiso3code").asText("");
            // World Bank oznacza swiat jako "1W" – uzywamy czytelniejszego WLD
            String iso2 = "WLD".equals(iso3) ? "WLD" : entry.path("country").path("id").asText("");
            int year = entry.path("date").asInt(0);
            if (iso2.isEmpty() || year == 0) continue;

            returnedCodes.add(iso2);
            returnedCodes.add(iso3);

            MacroIndicator record = records.computeIfAbsent(iso2 + "|" + year, k -> {
                MacroIndicator m = new MacroIndicator();
                m.setYear(year);
                m.setCountryCode(iso2);
                return m;
            });
            JsonNode value = entry.path("value");
            if (value.isNumber()) {
                setter.accept(record, value.decimalValue());
            }
        }
    }

    @Override
    public void close() {
        http.close();
    }
}
