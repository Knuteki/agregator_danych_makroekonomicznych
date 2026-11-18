package com.agregator.load;

import com.agregator.model.AgregatedRecord;
import com.opencsv.CSVWriter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.FileWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Warstwa Load – eksport danych do pliku CSV przy uzyciu biblioteki OpenCSV.
 *
 * Generuje plik gotowy do analizy w:
 *   - Python (pandas)
 *   - R (read.csv)
 *   - Microsoft Excel (UTF-8, separator przecinek)
 *
 * Naglowki CSV odpowiadaja kolumnom tabeli Oracle EFEKT_SZMINKI_ANALIZA.
 *
 * Etap 4 – warstwa Load.
 */
public class CsvExporter {

    private static final Logger log = LoggerFactory.getLogger(CsvExporter.class);

    /** Naglowki kolumn – kompatybilne z tabel Oracle */
    private static final String[] HEADERS = {
        "year",
        "country_code",
        "inflation_rate_pct",
        "unemployment_rate_pct",
        "gdp_growth_rate_pct",
        "total_box_office_usd",
        "movies_count",
        "top_movie_title",
        "created_at"
    };

    private final String outputPath;  // np. "efekt_szminki_output.csv"

    public CsvExporter(String outputPath) {
        this.outputPath = outputPath;
    }

    /**
     * Eksportuje liste AgregatedRecord do pliku CSV.
     *
     * Format: separator przecinek, cytowanie standardowe OpenCSV,
     *         kodowanie UTF-8 (kompatybilne z Excel przez BOM).
     *
     * @param records lista rekordow do eksportu
     * @throws IOException jesli nie mozna zapisac pliku
     */
    public void exportToCsv(List<AgregatedRecord> records) throws IOException {
        log.info("[CSV] Eksport {} rekordow do pliku: {}", records.size(), outputPath);

        try (CSVWriter writer = new CSVWriter(
                new FileWriter(outputPath, StandardCharsets.UTF_8),
                CSVWriter.DEFAULT_SEPARATOR,       // przecinek ','
                CSVWriter.DEFAULT_QUOTE_CHARACTER, // cudzyslow '"'
                CSVWriter.DEFAULT_ESCAPE_CHARACTER,
                CSVWriter.DEFAULT_LINE_END)) {

            // Zapisz naglowek
            writer.writeNext(HEADERS);

            // Zapisz rekordy
            for (AgregatedRecord r : records) {
                writer.writeNext(toRow(r));
            }

            writer.flush();
        }

        log.info("[CSV] Plik CSV zapisany: {}", outputPath);
    }

    // ----------------------------------------------------------------
    // Metody pomocnicze – prywatne
    // ----------------------------------------------------------------

    /**
     * Konwertuje AgregatedRecord do tablicy Stringow (jeden wiersz CSV).
     * null-e zamieniane sa na pusty String "".
     */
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
            r.getCreatedAt() != null ? r.getCreatedAt().toString() : ""
        };
    }

    private String safe(Object value) {
        return value != null ? value.toString() : "";
    }
}
