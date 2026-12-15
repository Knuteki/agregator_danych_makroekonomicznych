package com.agregator.load;

import com.agregator.model.AgregatedRecord;
import com.agregator.model.SpendingCategory;
import com.opencsv.CSVWriter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.Writer;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;

public class CsvExporter {
    private static final Logger log = LoggerFactory.getLogger(CsvExporter.class);

    private static String[] headers(int topN) {
        return new String[]{
        "year",
        "country_code",
        "inflation_rate_pct",
        "unemployment_rate_pct",
        "gdp_growth_rate_pct",
        "top" + topN + "_box_office_usd",
        "movies_count",
        "top_movie_title",
        "top_movie_revenue_usd",
        "unemployment_change_pp",
        "gdp_per_capita_growth_pct",
        "consumption_per_capita_growth_pct",
        "population",
        "culture_spending_per_capita_eur",
        "culture_spending_real_per_capita_eur2020",
        "culture_real_growth_pct",
        "culture_share_pct",
        "culture_share_change_pp",
        "box_office_real_usd2010",
        "box_office_real_growth_pct",
        "pandemic_year",
        "economic_slowdown",
        "lipstick_basis",
        "lipstick_effect",
        "assessed_growth_pct",
        "usual_growth_pct",
        "excess_growth_pp",
        "relative_excess_pp",
        "small_pleasures_excess_pp",
        "big_purchases_excess_pp",
        "cars_growth_pct",
        "holidays_growth_pct",
        "personal_care_growth_pct",
        "restaurants_growth_pct",
        "world_coverage_pct",
        "event_type",
        "event_name",
        "imputed_fields",
        "created_at"
        };
    }

    private final String outputPath;

    private final CsvFormat format;
    private final int topN;

    public CsvExporter(String outputPath, CsvFormat format, int topN) {
        this.outputPath = outputPath;
        this.format = format;
        this.topN = topN;
    }

    public void exportToCsv(List<AgregatedRecord> records) throws IOException {
        log.info("[CSV] Eksport {} rekordow do pliku: {}", records.size(), outputPath);

        Path target = Path.of(outputPath).toAbsolutePath();
        Files.createDirectories(target.getParent());

        Path temp = target.resolveSibling(target.getFileName() + ".tmp");
        try {
            writeCsv(temp, records);
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }

        log.info("[CSV] Plik CSV zapisany: {}", outputPath);
    }

    private void writeCsv(Path path, List<AgregatedRecord> records) throws IOException {
        Writer out = Files.newBufferedWriter(path, StandardCharsets.UTF_8);
        try (CSVWriter writer = new CSVWriter(
                out,
                format.separator,
                CSVWriter.DEFAULT_QUOTE_CHARACTER,
                CSVWriter.DEFAULT_ESCAPE_CHARACTER,
                CSVWriter.DEFAULT_LINE_END)) {
            out.write('\uFEFF');
            writer.writeNext(headers(topN), false);

            for (AgregatedRecord r : records) {
                writer.writeNext(toRow(r), false);
            }

            if (writer.checkError()) {
                throw new IOException("Blad zapisu do " + path, writer.getException());
            }
        }
    }

    private String[] toRow(AgregatedRecord r) {
        return new String[]{
            safe(r.getYear()),
            safe(r.getCountryCode()),
            safe(r.getInflationRate()),
            safe(r.getUnemploymentRate()),
            safe(r.getGdpGrowthRate()),
            safe(r.getTotalBoxOfficeUSD()),
            safe(r.getMoviesCount()),
            r.getTopMovieTitle() != null ? r.getTopMovieTitle() : "",
            safe(r.getTopMovieRevenueUSD()),
            safe(r.getUnemploymentChange()),
            safe(r.getGdpPerCapitaGrowth()),
            safe(r.getConsumptionPerCapitaGrowth()),
            safe(r.getPopulation()),
            safe(r.getCulturePerCapitaEUR()),
            safe(r.getCultureRealPerCapitaEUR()),
            safe(r.getCultureRealGrowthPct()),
            safe(r.getCultureSharePct()),
            safe(r.getCultureShareChange()),
            safe(r.getBoxOfficeRealUSD()),
            safe(r.getBoxOfficeRealGrowthPct()),
            safe(r.getPandemicYear()),
            safe(r.getEconomicSlowdown()),
            safe(r.getLipstickBasis()),
            safe(r.getLipstickEffect()),
            safe(r.getAssessedGrowthPct()),
            safe(r.getUsualGrowthPct()),
            safe(r.getExcessGrowthPp()),
            safe(r.getRelativeExcessPp()),
            safe(r.getSmallPleasuresExcessPp()),
            safe(r.getBigPurchasesExcessPp()),
            safe(r.getCategoryGrowth().get(SpendingCategory.CARS)),
            safe(r.getCategoryGrowth().get(SpendingCategory.HOLIDAYS)),
            safe(r.getCategoryGrowth().get(SpendingCategory.PERSONAL_CARE)),
            safe(r.getCategoryGrowth().get(SpendingCategory.RESTAURANTS)),
            safe(r.getWorldCoveragePct()),
            safe(r.getEventType()),
            safe(r.getEventName()),
            String.join("|", r.getImputedFields()),
            r.getCreatedAt() != null ? r.getCreatedAt().toString() : ""
        };
    }

    private String safe(Object value) {
        if (value instanceof Boolean flag) return flag ? "TAK" : "NIE";
        if (value instanceof BigDecimal number) return number.toPlainString().replace('.', format.decimalPoint);
        return value != null ? value.toString() : "";
    }
}
