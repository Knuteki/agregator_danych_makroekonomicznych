package com.agregator.extract;

import com.agregator.model.HouseholdSpending;
import com.agregator.model.SpendingCategory;
import com.opencsv.CSVReader;
import com.opencsv.exceptions.CsvValidationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.StringReader;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.stream.Collectors;

public class OecdClient implements AutoCloseable {
    private static final Logger log = LoggerFactory.getLogger(OecdClient.class);
    private static final String BASE_URL = "https://sdmx.oecd.org/public/rest/data";
    private static final String DATAFLOW = "OECD.SDD.NAD,DSD_NAMAIN10@DF_TABLE5_T501,";

    private static final String NOMINAL = "V";
    private static final String REAL    = "LR";
    private static final String CULTURE = "CP094";
    private static final String TOTAL   = "_T";

    private static final Map<String, String> ISO2_TO_ISO3 = Map.of("GB", "GBR", "US", "USA");

    private static final Map<SpendingCategory, String> COICOP_1999 = Map.of(
            SpendingCategory.CARS, "CP071",
            SpendingCategory.HOLIDAYS, "CP096",
            SpendingCategory.PERSONAL_CARE, "CP121",
            SpendingCategory.RESTAURANTS, "CP111");

    private final String baseUrl;
    private final ApiHttpClient http;

    public OecdClient() {
        this(BASE_URL, new ApiHttpClient(1));
    }

    OecdClient(String baseUrl, ApiHttpClient http) {
        this.baseUrl = baseUrl;
        this.http = http;
    }

    public static boolean covers(String countryCode) {
        return ISO2_TO_ISO3.containsKey(countryCode);
    }

    public CompletableFuture<List<HouseholdSpending>> fetchAsync(Collection<String> countryCodes,
                                                               int startYear, int endYear) {
        Map<String, String> iso3ToIso2 = new LinkedHashMap<>();
        countryCodes.stream().distinct().filter(OecdClient::covers)
                .forEach(c -> iso3ToIso2.put(ISO2_TO_ISO3.get(c), c));
        if (iso3ToIso2.isEmpty()) return CompletableFuture.completedFuture(List.of());

        List<String> expenditure = new ArrayList<>(List.of(CULTURE, TOTAL));
        expenditure.addAll(COICOP_1999.values());
        String url = baseUrl + "/" + DATAFLOW + "/A." + String.join("+", iso3ToIso2.keySet())
                + ".S14.S1.P31DC._Z._Z." + String.join("+", expenditure) + ".XDC."
                + NOMINAL + "+" + REAL + ".N."
                + "?startPeriod=" + startYear + "&endPeriod=" + endYear + "&format=csvfile";

        return http.getText(url)
                .thenApply(body -> parse(body, iso3ToIso2))
                .exceptionally(error -> {
                    Throwable cause = error instanceof CompletionException && error.getCause() != null
                            ? error.getCause() : error;
                    if (cause instanceof ApiHttpClient.HttpStatusException status && status.status == 404) {
                        log.warn("[OECD] Brak danych o wydatkach dla krajow {}", iso3ToIso2.values());
                        return List.of();
                    }
                    throw error instanceof CompletionException ce ? ce : new CompletionException(error);
                });
    }

    private List<HouseholdSpending> parse(String body, Map<String, String> iso3ToIso2) {
        Map<String, BigDecimal> values = new HashMap<>();
        Map<String, String> currencies = new HashMap<>();
        try (CSVReader reader = new CSVReader(new StringReader(body))) {
            String[] header = reader.readNext();
            if (header == null) throw new IllegalStateException("OECD: pusta odpowiedz");
            Map<String, Integer> col = new HashMap<>();
            for (int i = 0; i < header.length; i++) col.put(header[i].replace("﻿", "").trim(), i);
            for (String required : List.of("REF_AREA", "EXPENDITURE", "PRICE_BASE", "TIME_PERIOD", "OBS_VALUE")) {
                if (!col.containsKey(required)) {
                    throw new IllegalStateException("OECD: nieoczekiwany format odpowiedzi (brak kolumny " + required + ")");
                }
            }
            String[] line;
            while ((line = reader.readNext()) != null) {
                String raw = line[col.get("OBS_VALUE")].trim();
                if (raw.isEmpty()) continue;
                int multiplier = 6;
                Integer multColumn = col.get("UNIT_MULT");
                if (multColumn != null && !line[multColumn].isBlank()) multiplier = Integer.parseInt(line[multColumn].trim());
                BigDecimal millions = new BigDecimal(raw).movePointRight(multiplier - 6);
                String area = line[col.get("REF_AREA")];
                String price = line[col.get("PRICE_BASE")];
                String time = line[col.get("TIME_PERIOD")];
                values.put(key(area, line[col.get("EXPENDITURE")], price, time), millions);
                Integer currencyColumn = col.get("CURRENCY");
                if (currencyColumn != null && NOMINAL.equals(price)) currencies.put(area, line[currencyColumn].trim());
            }
        } catch (IOException | CsvValidationException e) {
            throw new IllegalStateException("OECD: nie mozna odczytac odpowiedzi: " + e.getMessage(), e);
        }

        List<HouseholdSpending> result = new ArrayList<>();
        iso3ToIso2.forEach((iso3, iso2) -> {
            boolean any = false;
            List<String> years = values.keySet().stream()
                    .filter(k -> k.startsWith(iso3 + "|"))
                    .map(k -> k.substring(k.lastIndexOf('|') + 1))
                    .distinct().sorted().toList();
            for (String year : years) {
                BigDecimal nominal = values.get(key(iso3, CULTURE, NOMINAL, year));
                BigDecimal real    = values.get(key(iso3, CULTURE, REAL, year));
                BigDecimal total   = values.get(key(iso3, TOTAL, NOMINAL, year));
                Map<SpendingCategory, BigDecimal> other = new EnumMap<>(SpendingCategory.class);
                COICOP_1999.forEach((category, code) -> {
                    BigDecimal value = values.get(key(iso3, code, REAL, year));
                    if (value != null) other.put(category, value);
                });
                if (nominal != null || real != null || !other.isEmpty()) {
                    result.add(new HouseholdSpending(iso2, Integer.parseInt(year), nominal, real, total, other,
                            currencies.getOrDefault(iso3, "NATIONAL"), HouseholdSpending.OECD));
                    any |= nominal != null || real != null;
                }
            }
            if (!any) log.warn("[OECD] Brak danych o wydatkach na rekreacje i kulture dla kraju {}", iso2);
        });
        log.info("[OECD] Pobrano {} rekordow wydatkow gospodarstw ({})", result.size(),
                iso3ToIso2.values().stream().collect(Collectors.joining(", ")));
        return result;
    }

    private static String key(String area, String expenditure, String price, String year) {
        return area + "|" + expenditure + "|" + price + "|" + year;
    }

    @Override
    public void close() {
        http.close();
    }
}
