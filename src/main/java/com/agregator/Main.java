package com.agregator;

import com.agregator.extract.TmdbClient;
import com.agregator.extract.WorldBankClient;
import com.agregator.load.CsvExporter;
import com.agregator.load.OracleDatabaseLoader;
import com.agregator.model.AgregatedRecord;
import com.agregator.model.MacroIndicator;
import com.agregator.model.MovieData;
import com.agregator.transform.DataCleaner;
import com.agregator.transform.DataMerger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;

/**
 * Punkt wejscia aplikacji ETL Pipeline – "Efekt Szminki".
 *
 * Uzycie z wiersza polecen:
 *   java -jar agregator-makro-filmowy-1.0-SNAPSHOT.jar [--start-year RRRR] [--end-year RRRR]
 *
 * Przyklad:
 *   java -jar agregator.jar --start-year 2010 --end-year 2024
 *
 * Bez argumentow pobiera dane za ostatnie 15 lat.
 *
 * Konfiguracja: src/main/resources/config.properties
 *
 * Etap 5 – integracja wszystkich warstw + CLI.
 */
public class Main {

    private static final Logger log = LoggerFactory.getLogger(Main.class);

    /** Domyslna liczba lat wstecz jesli nie podano argumentow CLI */
    private static final int DEFAULT_YEARS_BACK = 15;

    public static void main(String[] args) {
        printBanner();

        // ============================================================
        // 1. Parsowanie argumentow CLI
        // ============================================================
        int[] yearRange = parseYearArgs(args);
        int startYear   = yearRange[0];
        int endYear     = yearRange[1];
        log.info("Zakres danych: {} – {}", startYear, endYear);

        // ============================================================
        // 2. Wczytanie konfiguracji z config.properties
        // ============================================================
        Properties cfg         = loadConfig();
        String tmdbApiKey      = cfg.getProperty("tmdb.api.key",           "WSTAW_KLUCZ_TMDB_TUTAJ");
        String oracleUrl       = cfg.getProperty("oracle.jdbc.url",        "jdbc:oracle:thin:@localhost:1521:XE");
        String oracleUser      = cfg.getProperty("oracle.username",        "system");
        String oraclePass      = cfg.getProperty("oracle.password",        "oracle");
        String csvPath         = cfg.getProperty("output.csv.path",        "efekt_szminki_output.csv");
        boolean skipDb         = Boolean.parseBoolean(cfg.getProperty("skip.database", "true"));
        int batchSize          = Integer.parseInt(cfg.getProperty("db.batch.size",     "50"));
        int topNMovies         = Integer.parseInt(cfg.getProperty("tmdb.top.n.movies", "10"));
        String countryCode     = cfg.getProperty("worldbank.country.code", "PL");

        // ============================================================
        // STAGE 1/3 – EXTRACT: pobieranie danych rownolegly
        // ============================================================
        log.info("╔══════════════════════════════════════╗");
        log.info("║  STAGE 1/3 – EXTRACT                 ║");
        log.info("╚══════════════════════════════════════╝");

        int yearsSpan = endYear - startYear + 2; // +2 bufor dla API World Bank
        WorldBankClient worldBankClient = new WorldBankClient(countryCode, yearsSpan);
        TmdbClient tmdbClient           = new TmdbClient(tmdbApiKey, topNMovies);

        List<Integer> years = IntStream.rangeClosed(startYear, endYear)
                .boxed()
                .toList();

        // Uruchamiamy oba zapytania ROWNOCZEGLNIE (nie czekamy na pierwsze)
        CompletableFuture<List<MacroIndicator>> macroFuture  =
                worldBankClient.fetchAllIndicatorsAsync();
        CompletableFuture<List<MovieData>>      moviesFuture =
                tmdbClient.fetchMoviesForYearsAsync(years);

        // Czekamy na oba rezultaty
        List<MacroIndicator> rawMacro  = macroFuture.join();
        List<MovieData>      rawMovies = moviesFuture.join();

        log.info("[EXTRACT] Pobrano {} rekordow makro i {} filmow",
                rawMacro.size(), rawMovies.size());

        // ============================================================
        // STAGE 2/3 – TRANSFORM: czyszczenie i scalanie
        // ============================================================
        log.info("╔══════════════════════════════════════╗");
        log.info("║  STAGE 2/3 – TRANSFORM               ║");
        log.info("╚══════════════════════════════════════╝");

        DataCleaner cleaner = new DataCleaner();
        List<MacroIndicator> cleanMacro  = cleaner.cleanMacroIndicators(rawMacro);
        List<MovieData>      cleanMovies = cleaner.cleanMovies(rawMovies);

        // Filtrujemy makro tylko do zadanego zakresu lat
        List<MacroIndicator> filteredMacro = cleanMacro.stream()
                .filter(m -> m.getYear() != null
                          && m.getYear() >= startYear
                          && m.getYear() <= endYear)
                .toList();

        DataMerger merger               = new DataMerger();
        List<AgregatedRecord> merged    = merger.merge(filteredMacro, cleanMovies);
        log.info("[TRANSFORM] Scalono {} rekordow AgregatedRecord", merged.size());

        if (merged.isEmpty()) {
            log.warn("Brak danych do zapisu. Sprawdz klucz API TMDB w config.properties.");
            log.warn("Jesli klucz jest wpisany poprawnie, sprobuj --start-year 2010 --end-year 2020");
            return;
        }

        // ============================================================
        // STAGE 3/3 – LOAD: zapis do Oracle i CSV
        // ============================================================
        log.info("╔══════════════════════════════════════╗");
        log.info("║  STAGE 3/3 – LOAD                    ║");
        log.info("╚══════════════════════════════════════╝");

        // 3a. Zapis do Oracle (mozna pomijac przez skip.database=true)
        if (!skipDb) {
            try {
                OracleDatabaseLoader dbLoader =
                        new OracleDatabaseLoader(oracleUrl, oracleUser, oraclePass, batchSize);
                int saved = dbLoader.loadRecords(merged);
                log.info("[LOAD] Zapisano {} wierszy do Oracle DB", saved);
            } catch (RuntimeException e) {
                log.error("[LOAD] Oracle nieudane: {}. Kontynuuje eksport CSV.", e.getMessage());
            }
        } else {
            log.info("[LOAD] Pominieto Oracle (skip.database=true w config.properties)");
        }

        // 3b. Eksport do pliku CSV (zawsze wykonywany)
        try {
            CsvExporter csvExporter = new CsvExporter(csvPath);
            csvExporter.exportToCsv(merged);
            log.info("[LOAD] Plik CSV wygenerowany: {}", csvPath);
        } catch (IOException e) {
            log.error("[LOAD] Blad eksportu CSV: {}", e.getMessage());
        }

        printSummary(merged, csvPath);
    }

    // ================================================================
    // Metody pomocnicze – prywatne
    // ================================================================

    /**
     * Parsuje argumenty CLI: --start-year RRRR --end-year RRRR
     *
     * @param args tablica argumentow z main()
     * @return int[]{startYear, endYear}
     */
    private static int[] parseYearArgs(String[] args) {
        int currentYear = java.time.Year.now().getValue();
        int startYear   = currentYear - DEFAULT_YEARS_BACK;
        int endYear     = currentYear - 1; // dane za poprzedni rok sa zwykle kompletne

        for (int i = 0; i < args.length - 1; i++) {
            if ("--start-year".equals(args[i])) {
                try { startYear = Integer.parseInt(args[i + 1]); }
                catch (NumberFormatException e) {
                    log.warn("Nieprawidlowa wartosc --start-year: {}", args[i + 1]);
                }
            } else if ("--end-year".equals(args[i])) {
                try { endYear = Integer.parseInt(args[i + 1]); }
                catch (NumberFormatException e) {
                    log.warn("Nieprawidlowa wartosc --end-year: {}", args[i + 1]);
                }
            }
        }

        // Ochrona przed bledem zakresu
        if (startYear > endYear) {
            log.warn("start-year ({}) > end-year ({}) – zamieniam wartosci", startYear, endYear);
            int tmp = startYear; startYear = endYear; endYear = tmp;
        }
        if (endYear > currentYear) {
            log.warn("end-year ({}) jest w przyszlosci – przycinam do {}", endYear, currentYear - 1);
            endYear = currentYear - 1;
        }

        return new int[]{startYear, endYear};
    }

    /**
     * Wczytuje konfiguracje z pliku config.properties na classpath.
     * Jesli plik nie istnieje, zwraca pusta Properties (uzywane sa wartosci domyslne).
     */
    private static Properties loadConfig() {
        Properties props = new Properties();
        try (InputStream is = Main.class.getClassLoader()
                                        .getResourceAsStream("config.properties")) {
            if (is == null) {
                log.warn("Nie znaleziono config.properties na classpath – uzywam wartosci domyslnych");
                return props;
            }
            props.load(is);
            log.info("Konfiguracja wczytana z config.properties");
        } catch (IOException e) {
            log.error("Blad wczytywania config.properties: {}", e.getMessage());
        }
        return props;
    }

    private static void printBanner() {
        log.info("╔══════════════════════════════════════════╗");
        log.info("║   ETL Pipeline – Efekt Szminki  v1.0    ║");
        log.info("║   World Bank API + TMDB API => CSV/DB   ║");
        log.info("╚══════════════════════════════════════════╝");
    }

    private static void printSummary(List<AgregatedRecord> merged, String csvPath) {
        log.info("╔══════════════════════════════════════════╗");
        log.info("║   Pipeline zakonczony pomyslnie!         ║");
        log.info("║   Rekordy: {:>5}  |  Plik: {}",
                merged.size(), csvPath);
        log.info("╚══════════════════════════════════════════╝");

        // Podglad kilku rekordow w logach
        log.info("Podglad pierwszych 3 rekordow:");
        merged.stream().limit(3).forEach(r -> log.info("  {}", r));
    }
}
