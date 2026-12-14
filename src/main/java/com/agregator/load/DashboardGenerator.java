package com.agregator.load;

import com.agregator.model.AgregatedRecord;
import com.agregator.model.SpendingCategory;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * Generuje samodzielny dashboard HTML (jeden plik, bez bibliotek z internetu)
 * z wykresami wszystkich wskaznikow.
 *
 * Szablon: src/main/resources/dashboard/template.html; dane trafiaja do niego
 * jako JSON w miejsce znacznika __DATA__.
 */
public class DashboardGenerator {

    private static final String TEMPLATE = "/dashboard/template.html";
    private static final String PLACEHOLDER = "__DATA__";

    private final ObjectMapper mapper = new ObjectMapper();

    public void generate(Path output, List<AgregatedRecord> records) throws IOException {
        String template;
        try (InputStream in = DashboardGenerator.class.getResourceAsStream(TEMPLATE)) {
            if (in == null) throw new IOException("Brak szablonu " + TEMPLATE + " na classpath");
            template = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        String html = template.replace(PLACEHOLDER, toJson(records));

        Path abs = output.toAbsolutePath();
        if (abs.getParent() != null) Files.createDirectories(abs.getParent());
        Path tmp = abs.resolveSibling(abs.getFileName() + ".tmp");
        Files.writeString(tmp, html, StandardCharsets.UTF_8);
        Files.move(tmp, abs, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    String toJson(List<AgregatedRecord> records) throws IOException {
        ObjectNode root = mapper.createObjectNode();
        root.put("generatedAt", LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS).toString());
        ArrayNode rows = root.putArray("records");
        for (AgregatedRecord r : records) {
            ObjectNode n = rows.addObject();
            n.put("year", r.getYear());
            n.put("country", r.getCountryCode());
            num(n, "inflation", r.getInflationRate());
            num(n, "unemployment", r.getUnemploymentRate());
            num(n, "unemploymentChange", r.getUnemploymentChange());
            num(n, "gdp", r.getGdpGrowthRate());
            num(n, "gdpPc", r.getGdpPerCapitaGrowth());
            num(n, "consumptionPc", r.getConsumptionPerCapitaGrowth());
            num(n, "cultureReal", r.getCultureRealPerCapitaEUR());
            num(n, "cultureGrowth", r.getCultureRealGrowthPct());
            num(n, "cultureShare", r.getCultureSharePct());
            num(n, "cultureShareChange", r.getCultureShareChange());
            num(n, "boxOfficeReal", r.getBoxOfficeRealUSD());
            num(n, "boxOfficeGrowth", r.getBoxOfficeRealGrowthPct());
            num(n, "topMovieRevenue", r.getTopMovieRevenueUSD());
            num(n, "assessedGrowth", r.getAssessedGrowthPct());
            num(n, "usualGrowth", r.getUsualGrowthPct());
            num(n, "excessGrowth", r.getExcessGrowthPp());
            num(n, "relativeExcess", r.getRelativeExcessPp());
            num(n, "smallExcess", r.getSmallPleasuresExcessPp());
            num(n, "bigExcess", r.getBigPurchasesExcessPp());
            ObjectNode growth = n.putObject("categoryGrowth");
            ObjectNode excess = n.putObject("categoryExcess");
            for (SpendingCategory category : SpendingCategory.values()) {
                num(growth, category.key(), r.getCategoryGrowth().get(category));
                num(excess, category.key(), r.getCategoryExcess().get(category));
            }
            n.put("eventType", r.getEventType() != null ? r.getEventType().name() : null);
            n.put("eventName", r.getEventName());
            n.put("topMovie", r.getTopMovieTitle());
            n.put("pandemic", Boolean.TRUE.equals(r.getPandemicYear()));
            n.put("slowdown", Boolean.TRUE.equals(r.getEconomicSlowdown()));
            n.put("effect", r.getLipstickEffect() == null ? "BRAK_DANYCH" : r.getLipstickEffect().name());
            n.put("basis", r.getLipstickBasis());
            ArrayNode imp = n.putArray("imputed");
            if (r.getImputedFields() != null) r.getImputedFields().forEach(imp::add);
        }
        return mapper.writeValueAsString(root)
                .replace("</", "<\\/")
                .replace("<!--", "\\u003c!--")
                .replace("\u2028", "\\u2028")
                .replace("\u2029", "\\u2029");
    }

    private static void num(ObjectNode n, String key, BigDecimal v) {
        if (v == null) n.putNull(key);
        else n.put(key, v.doubleValue());
    }
}
