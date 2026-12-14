package com.agregator;

import com.agregator.extract.EurostatClient;
import com.agregator.extract.TmdbClient;
import com.agregator.extract.WorldBankClient;
import com.agregator.analysis.AiAnalysis;
import com.agregator.analysis.AiAnalyst;
import com.agregator.load.CsvExporter;
import com.agregator.load.DashboardGenerator;
import com.agregator.load.CsvFormat;
import com.agregator.load.OracleDatabaseLoader;
import com.agregator.model.AgregatedRecord;
import com.agregator.model.CultureSpending;
import com.agregator.model.MacroIndicator;
import com.agregator.model.MovieData;
import com.agregator.transform.DataCleaner;
import com.agregator.transform.DataMerger;
import com.agregator.transform.LipstickAnalyzer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Year;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.stream.IntStream;

/**
 * Punkt wejscia aplikacji ETL Pipeline – "Efekt Szminki".
 *
 * Uzycie z wiersza polecen:
 *   java -jar agregator-makro-filmowy-1.0-SNAPSHOT.jar [--start-year RRRR] [--end-year RRRR]
 *                                                 [--countries PL,DE,US]
 *
 * Przyklad:
 *   java -jar agregator.jar --start-year 2010 --end-year 2024
 *
 * Bez argumentow pobiera dane od 2000 do poprzedniego roku.
 *
 * Konfiguracja: src/main/resources/config.properties
 *
 * Etap 5 – integracja wszystkich warstw + CLI.
 */
public class Main {

    private static final Logger log = LoggerFactory.getLogger(Main.class);

    /** Domyslny poczatek zakresu – obejmuje kryzys 2008–2009 */
    private static final int DEFAULT_START_YEAR = 2000;

    /** Kraje uzywane, gdy brak ich w CLI i w config.properties */
    private static final String DEFAULT_COUNTRIES = "PL,DE,FR,GB,US,WLD";

    public static void main(String[] args) {
        int exitCode;
        try {
            exitCode = run(args);
        } catch (IllegalArgumentException e) {
            log.error("Nieprawidlowe parametry: {}", e.getMessage());
            log.error("Uzycie: [--start-year RRRR] [--end-year RRRR] [--countries PL,DE,US]");
            exitCode = 2;
        }
        if (exitCode != 0) System.exit(exitCode);
    }

    private static int run(String[] args) {
        printBanner();

        // ============================================================
        // 1. Konfiguracja i argumenty CLI
        // ============================================================
        Properties cfg     = loadConfig();
        CliArgs cli        = CliArgs.parse(args, Year.now().getValue(), DEFAULT_START_YEAR);
        int startYear      = cli.startYear();
        int endYear        = cli.endYear();

        String tmdbApiKey  = secret(cfg, "TMDB_API_KEY",    "tmdb.api.key",    "");
        String oraclePass  = secret(cfg, "ORACLE_PASSWORD", "oracle.password", "oracle");
        String oracleUrl   = cfg.getProperty("oracle.jdbc.url", "jdbc:oracle:thin:@localhost:1521:XE");
        String oracleUser  = cfg.getProperty("oracle.username", "system");
        String csvPath     = cfg.getProperty("output.csv.path", "efekt_szminki_output.csv").trim();
        CsvFormat csvFormat = CsvFormat.parse(cfg.getProperty("csv.format", "standard"));
        boolean skipDb     = Boolean.parseBoolean(cfg.getProperty("skip.database", "true").trim());
        boolean aiEnabled  = Boolean.parseBoolean(cfg.getProperty("ai.enabled", "true").trim());
        String aiModel     = cfg.getProperty("ai.model", AiAnalyst.DEFAULT_MODEL).trim();
        String aiEffort    = cfg.getProperty("ai.effort", "high").trim();
        String dashPath    = cfg.getProperty("dashboard.path", "dashboard_efekt_szminki.html").trim();
        int batchSize      = positiveInt(cfg, "db.batch.size",     50);
        int topNMovies     = positiveInt(cfg, "tmdb.top.n.movies", 10);

        String countries = cli.countries() != null ? cli.countries()
                : cfg.getProperty("worldbank.country.codes",
                  cfg.getProperty("worldbank.country.code", DEFAULT_COUNTRIES));
        List<String> countryCodes = CliArgs.parseCountries(countries);

        if (tmdbApiKey.isBlank() || tmdbApiKey.contains("TUTAJ")) {
            throw new IllegalArgumentException("brak klucza TMDB (tmdb.api.key lub TMDB_API_KEY)");
        }
        log.info("Zakres danych: {} – {}, kraje: {}", startYear, endYear, countryCodes);

        // ============================================================
        // STAGE 1/3 – EXTRACT: pobieranie danych rownolegly
        // ============================================================
        log.info("╔══════════════════════════════════════╗");
        log.info("║  STAGE 1/3 – EXTRACT                 ║");
        log.info("╚══════════════════════════════════════╝");

        int fetchStart = startYear - 1;
        List<Integer> years = IntStream.rangeClosed(fetchStart, endYear)
                .boxed()
                .toList();

        List<MacroIndicator> rawMacro;
        List<MovieData>      rawMovies;
        List<CultureSpending> culture;
        Map<Integer, BigDecimal> usCpi;

        try (WorldBankClient worldBankClient = new WorldBankClient(countryCodes, fetchStart, endYear);
             EurostatClient eurostatClient   = new EurostatClient();
             TmdbClient tmdbClient           = new TmdbClient(tmdbApiKey, topNMovies)) {

            CompletableFuture<List<MacroIndicator>> macroFuture =
                    worldBankClient.fetchAllIndicatorsAsync();
            CompletableFuture<List<MovieData>> moviesFuture =
                    tmdbClient.fetchMoviesForYearsAsync(years);

            CompletableFuture<Map<Integer, BigDecimal>> cpiFuture = worldBankClient.fetchUsCpiAsync();
            CompletableFuture<List<CultureSpending>> cultureFuture = macroFuture.thenCompose(macro ->
                    eurostatClient.fetchAsync(
                            macro.stream().map(MacroIndicator::getCountryCode).distinct().toList(),
                            fetchStart, endYear));

            rawMacro  = macroFuture.join();
            culture   = cultureFuture.join();
            usCpi     = cpiFuture.join();
            rawMovies = moviesFuture.join();
        } catch (CompletionException e) {
            String message = e.getCause() != null ? e.getCause().getMessage() : e.getMessage();
            log.error("[EXTRACT] Nieudane: {}. Wyniki NIE zostaly zapisane.", message);
            if (String.valueOf(message).contains("HTTP 401")) {
                log.error("[EXTRACT] HTTP 401 – nieprawidlowy klucz API TMDB.");
            }
            return 1;
        }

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

        DataMerger merger               = new DataMerger();
        List<AgregatedRecord> all       = merger.merge(cleanMacro, cleanMovies);
        new LipstickAnalyzer().analyze(all, culture, usCpi);
        List<AgregatedRecord> merged    = all.stream()
                .filter(r -> r.getYear() >= startYear)
                .toList();
        log.info("[TRANSFORM] Scalono {} rekordow AgregatedRecord", merged.size());

        if (merged.isEmpty()) {
            log.warn("Brak danych do zapisu. Sprawdz kody krajow {} i zakres lat.", countryCodes);
            return 1;
        }

        // ============================================================
        // STAGE 3/3 – LOAD: zapis do Oracle i CSV
        // ============================================================
        log.info("╔══════════════════════════════════════╗");
        log.info("║  STAGE 3/3 – LOAD                    ║");
        log.info("╚══════════════════════════════════════╝");

        boolean failed = false;

        // 3a. Zapis do Oracle
        if (!skipDb) {
            try {
                OracleDatabaseLoader dbLoader =
                        new OracleDatabaseLoader(oracleUrl, oracleUser, oraclePass, batchSize);
                int saved = dbLoader.loadRecords(merged);
                log.info("[LOAD] Zapisano {} wierszy do Oracle DB", saved);
            } catch (RuntimeException e) {
                log.error("[LOAD] Oracle nieudane: {}. Kontynuuje eksport CSV.", e.getMessage());
                failed = true;
            }
        } else {
            log.info("[LOAD] Pominieto Oracle (skip.database=true w config.properties)");
        }

        // 3b. Eksport do pliku CSV
        try {
            CsvExporter csvExporter = new CsvExporter(csvPath, csvFormat, topNMovies);
            csvExporter.exportToCsv(merged);
            log.info("[LOAD] Plik CSV wygenerowany: {}", csvPath);
        } catch (IOException e) {
            log.error("[LOAD] Blad eksportu CSV: {}", e.getMessage());
            failed = true;
        }

        // 3c. Analiza AI
        AiAnalysis ai = null;
        String aiError = null;
        if (!aiEnabled) {
            aiError = "Analiza AI jest wyłączona (ai.enabled=false w config.properties).";
            log.info("[AI] Pominieto analize AI (ai.enabled=false)");
        } else if (!AiAnalyst.credentialsAvailable()) {
            aiError = "Brak klucza Anthropic API: ustaw zmienną środowiskową ANTHROPIC_API_KEY "
                    + "(albo zaloguj się: ant auth login).";
            log.warn("[AI] {} Dashboard powstanie bez raportu AI.", aiError);
        } else {
            try (AiAnalyst analyst = new AiAnalyst(aiModel, aiEffort)) {
                ai = analyst.analyze(merged);
            } catch (RuntimeException e) {
                aiError = "Analiza AI nieudana: " + e.getMessage();
                log.warn("[AI] {} Dashboard powstanie bez raportu AI. "
                        + "Ustaw ANTHROPIC_API_KEY albo ai.enabled=false.", aiError);
            }
        }

        // 3d. Dashboard HTML
        if (!dashPath.isEmpty()) {
            try {
                new DashboardGenerator().generate(Path.of(dashPath), merged, ai, aiError);
                log.info("[LOAD] Dashboard wygenerowany: {}", Path.of(dashPath).toAbsolutePath());
            } catch (IOException e) {
                log.error("[LOAD] Blad generowania dashboardu: {}", e.getMessage());
                failed = true;
            }
        }

        if (failed) {
            log.error("Pipeline zakonczony z bledami zapisu (patrz wyzej).");
            return 1;
        }
        printSummary(merged, csvPath);
        return 0;
    }

    // ================================================================
    // Metody pomocnicze – prywatne
    // ================================================================

    private static String secret(Properties cfg, String env, String key, String fallback) {
        String value = System.getenv(env);
        return value != null && !value.isBlank() ? value.trim() : cfg.getProperty(key, fallback).trim();
    }

    private static int positiveInt(Properties cfg, String key, int fallback) {
        String value = cfg.getProperty(key, String.valueOf(fallback)).trim();
        try {
            int n = Integer.parseInt(value);
            if (n > 0) return n;
        } catch (NumberFormatException ignored) {
        }
        throw new IllegalArgumentException(key + " musi byc liczba > 0, jest: " + value);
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
            props.load(new InputStreamReader(is, StandardCharsets.UTF_8));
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
        log.info("║   Rekordy: {}  |  Plik: {}", merged.size(), csvPath);
        log.info("╚══════════════════════════════════════════╝");

        log.info("Efekt szminki – lata spowolnienia z ocena:");
        merged.stream()
                .filter(r -> switch (r.getLipstickEffect()) {
                    case TAK, CZESCIOWY, NIE -> true;
                    default -> false;
                })
                .forEach(r -> log.info("  {} {}: {} (podstawa: {})", r.getYear(),
                        r.getCountryCode(), r.getLipstickEffect(), r.getLipstickBasis()));
    }
}
