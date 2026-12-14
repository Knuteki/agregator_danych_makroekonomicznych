package com.agregator.analysis;

import com.agregator.model.AgregatedRecord;
import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.models.beta.AnthropicBeta;
import com.anthropic.models.beta.messages.BetaOutputConfig;
import com.anthropic.models.beta.messages.BetaStopReason;
import com.anthropic.models.beta.messages.MessageCreateParams;
import com.anthropic.models.beta.messages.StructuredMessage;
import com.anthropic.models.beta.messages.StructuredMessageCreateParams;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Analiza zagregowanych danych przez Claude (Anthropic API).
 *
 * Wysyla do modelu tabele ze wszystkimi wskaznikami i ocenami regul
 * (LipstickAnalyzer) i prosi o raport w ustalonym formacie (AiReport).
 * Model nie liczy nic od nowa "na slepo" – interpretuje liczby z tabeli.
 *
 * Dane logowania: zmienna srodowiskowa ANTHROPIC_API_KEY
 * (albo profil z `ant auth login`). Klucz nigdy nie trafia do config.properties.
 */
public class AiAnalyst implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(AiAnalyst.class);

    public static final String DEFAULT_MODEL = "claude-opus-5-5";

    private static final String SYSTEM_PROMPT = """
            Jestes ekonomista analizujacym hipoteze "efektu szminki" (lipstick effect):
            w czasie spowolnienia gospodarczego ludzie ograniczaja duze wydatki,
            ale wydaja wiecej na drobne przyjemnosci, np. kino i kulture.

            Dostajesz tabele (TSV) przygotowana przez program ETL. Opis kolumn:
            - rok, kraj: kod ISO2; WLD = caly swiat
            - inflacja_proc, bezrobocie_proc, pkb_wzrost_proc: World Bank
            - bezrobocie_zmiana_pp: zmiana stopy bezrobocia r/r w punktach procentowych
            - pkb_os_wzrost_proc, konsumpcja_os_wzrost_proc: realny wzrost r/r na osobe
            - kultura_os_eur2020: realne wydatki gospodarstw na uslugi kulturalne
              (Eurostat COICOP CP096, w tym kino) na osobe, ceny 2020; tylko kraje UE
            - kultura_wzrost_proc: realny wzrost tych wydatkow r/r
            - kultura_udzial_proc, kultura_udzial_zmiana_pp: udzial w calej konsumpcji i jego zmiana
            - box_office_usd2010, box_office_wzrost_proc: SWIATOWE laczne przychody kinowe
              najwiekszych filmow roku (TMDB) w dolarach z 2010 r. (deflator: CPI USA) i ich realna
              zmiana r/r; ta sama wartosc w kazdym kraju danego roku – to NIE sa dane krajowe
            - top_film: film o najwiekszych przychodach w danym roku (swiatowo)
            - pandemia: lata 2020-2022, zaklocone zamknieciem kin
            - spowolnienie: TAK, gdy konsumpcja lub PKB na osobe spadly albo bezrobocie wzroslo o >= 0,5 pp
            - ocena_regul: wynik prostej reguly (TAK / CZESCIOWY / NIE / BRAK_SPOWOLNIENIA /
              BRAK_DANYCH / PANDEMIA); podstawa: KULTURA_KRAJ (Eurostat) albo BOX_OFFICE_SWIAT (dla WLD)
            - uzupelnione: pola uzupelnione srednia kraju, bo zrodlo nie mialo danych

            Zasady:
            - Pisz po polsku, prostym jezykiem, dla osoby bez wyksztalcenia ekonomicznego.
            - Opieraj sie wylacznie na liczbach z tabeli; przytaczaj je (rok, kraj, wartosc).
            - Mozesz nie zgodzic sie z ocena regul, jesli liczby na to wskazuja – napisz dlaczego.
            - Odrozniaj korelacje od przyczynowosci; mala liczba lat spowolnienia to slaby dowod.
            - Dla krajow spoza UE (np. US, GB) nie ma danych o wydatkach na kulture – powiedz to
              wprost zamiast zgadywac.
            - Lata pandemii traktuj osobno.
            """;

    private final AnthropicClient client;
    private final String model;
    private final BetaOutputConfig.Effort effort;
    private final long maxTokens;

    /** Klient z domyslnymi danymi logowania (ANTHROPIC_API_KEY lub profil ant). */
    public AiAnalyst(String model, String effort) {
        this(AnthropicOkHttpClient.fromEnv(), model, effort, 16_000L);
    }

    /** Konstruktor dla testow – pozwala wstrzyknac klienta z innym adresem. */
    public AiAnalyst(AnthropicClient client, String model, String effort, long maxTokens) {
        this.client = client;
        this.model = (model == null || model.isBlank()) ? DEFAULT_MODEL : model.trim();
        this.effort = BetaOutputConfig.Effort.of(
                (effort == null || effort.isBlank()) ? "high" : effort.trim().toLowerCase(Locale.ROOT));
        this.maxTokens = maxTokens;
    }

    /**
     * Czy sa jakiekolwiek dane logowania: klucz/token w zmiennych srodowiskowych
     * albo profil zapisany przez `ant auth login`.
     */
    public static boolean credentialsAvailable() {
        for (String env : List.of("ANTHROPIC_API_KEY", "ANTHROPIC_AUTH_TOKEN")) {
            String v = System.getenv(env);
            if (v != null && !v.isBlank()) return true;
        }
        String profile = System.getenv("ANTHROPIC_PROFILE");
        if (profile != null && !profile.isBlank()) return true;
        String xdg = System.getenv("XDG_CONFIG_HOME");
        java.nio.file.Path cfg = (xdg != null && !xdg.isBlank())
                ? java.nio.file.Path.of(xdg, "anthropic")
                : java.nio.file.Path.of(System.getProperty("user.home"), ".config", "anthropic");
        return java.nio.file.Files.isDirectory(cfg);
    }

    /**
     * Wysyla dane do Claude i zwraca raport.
     *
     * @throws AiAnalysisException gdy model odmowi, przerwie odpowiedz lub API zwroci blad
     */
    public AiAnalysis analyze(List<AgregatedRecord> records) {
        String table = toTable(records);
        String stats = ruleStats(records);
        log.info("[AI] Wysylam {} wierszy do modelu {} (effort={})", records.size(), model, effort);

        StructuredMessageCreateParams<AiReport> params = MessageCreateParams.builder()
                .model(model)
                .maxTokens(maxTokens)
                .system(SYSTEM_PROMPT)
                .addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01)
                .fallbacksDefault()
                .outputConfig(AiReport.class, effort)
                .addUserMessage("""
                        Podsumowanie ocen regul:
                        %s

                        Dane:
                        <dane>
                        %s
                        </dane>

                        Przeanalizuj, czy w tych danych widac efekt szminki – ogolnie, w kazdym kraju
                        i w kluczowych latach – i przygotuj raport.
                        """.formatted(stats, table))
                .build();

        StructuredMessage<AiReport> response;
        try {
            response = client.beta().messages().create(params);
        } catch (RuntimeException e) {
            throw new AiAnalysisException("Wywolanie Anthropic API nie powiodlo sie: " + e.getMessage(), e);
        }

        BetaStopReason stop = response.stopReason().orElse(null);
        if (BetaStopReason.REFUSAL.equals(stop)) {
            throw new AiAnalysisException("Model odmowil odpowiedzi (stop_reason=refusal)", null);
        }
        if (BetaStopReason.MAX_TOKENS.equals(stop)) {
            throw new AiAnalysisException("Odpowiedz modelu zostala ucieta (max_tokens="
                    + maxTokens + ") – zwieksz ai.max.tokens", null);
        }

        AiReport report = response.content().stream()
                .flatMap(block -> block.text().stream())
                .map(text -> text.text())
                .findFirst()
                .orElseThrow(() -> new AiAnalysisException("Odpowiedz modelu nie zawiera raportu", null));

        long in = response.usage().inputTokens();
        long out = response.usage().outputTokens();
        log.info("[AI] Raport gotowy: {} (tokeny: {} wej. / {} wyj.)", report.headline(), in, out);
        return new AiAnalysis(report, model, LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS), in, out);
    }

    /** Tabela TSV z najwazniejszymi kolumnami – zwiezla, zeby nie marnowac tokenow. */
    static String toTable(List<AgregatedRecord> records) {
        List<Map.Entry<String, Function<AgregatedRecord, Object>>> cols = List.of(
                Map.entry("rok", AgregatedRecord::getYear),
                Map.entry("kraj", AgregatedRecord::getCountryCode),
                Map.entry("inflacja_proc", AgregatedRecord::getInflationRate),
                Map.entry("bezrobocie_proc", AgregatedRecord::getUnemploymentRate),
                Map.entry("bezrobocie_zmiana_pp", AgregatedRecord::getUnemploymentChange),
                Map.entry("pkb_wzrost_proc", AgregatedRecord::getGdpGrowthRate),
                Map.entry("pkb_os_wzrost_proc", AgregatedRecord::getGdpPerCapitaGrowth),
                Map.entry("konsumpcja_os_wzrost_proc", AgregatedRecord::getConsumptionPerCapitaGrowth),
                Map.entry("kultura_os_eur2020", AgregatedRecord::getCultureRealPerCapitaEUR),
                Map.entry("kultura_wzrost_proc", AgregatedRecord::getCultureRealGrowthPct),
                Map.entry("kultura_udzial_proc", AgregatedRecord::getCultureSharePct),
                Map.entry("kultura_udzial_zmiana_pp", AgregatedRecord::getCultureShareChange),
                Map.entry("box_office_usd2010", AgregatedRecord::getBoxOfficeRealUSD),
                Map.entry("box_office_wzrost_proc", AgregatedRecord::getBoxOfficeRealGrowthPct),
                Map.entry("top_film", AgregatedRecord::getTopMovieTitle),
                Map.entry("pandemia", r -> yesNo(r.getPandemicYear())),
                Map.entry("spowolnienie", r -> yesNo(r.getEconomicSlowdown())),
                Map.entry("ocena_regul", AgregatedRecord::getLipstickEffect),
                Map.entry("podstawa", AgregatedRecord::getLipstickBasis),
                Map.entry("uzupelnione", r -> r.getImputedFields() == null ? ""
                        : String.join("|", r.getImputedFields())));

        StringBuilder sb = new StringBuilder();
        sb.append(cols.stream().map(Map.Entry::getKey).collect(Collectors.joining("\t"))).append('\n');
        for (AgregatedRecord r : records) {
            sb.append(cols.stream().map(c -> format(c.getValue().apply(r)))
                    .collect(Collectors.joining("\t"))).append('\n');
        }
        return sb.toString();
    }

    static String ruleStats(List<AgregatedRecord> records) {
        Map<String, Map<String, Long>> byCountry = new TreeMap<>();
        for (AgregatedRecord r : records) {
            String effect = r.getLipstickEffect() == null ? "BRAK_DANYCH" : r.getLipstickEffect().name();
            byCountry.computeIfAbsent(r.getCountryCode(), k -> new TreeMap<>()).merge(effect, 1L, Long::sum);
        }
        return byCountry.entrySet().stream()
                .map(e -> e.getKey() + ": " + e.getValue())
                .collect(Collectors.joining("\n"));
    }

    private static String yesNo(Boolean b) {
        return b == null ? "" : (b ? "TAK" : "NIE");
    }

    private static String format(Object v) {
        if (v == null) return "";
        if (v instanceof BigDecimal bd) return bd.stripTrailingZeros().toPlainString();
        return v.toString().replace('\t', ' ').replace('\n', ' ');
    }

    @Override
    public void close() {
        client.close();
    }

    /** Blad analizy AI – pipeline traktuje go jako ostrzezenie, nie przerywa pracy. */
    public static class AiAnalysisException extends RuntimeException {
        public AiAnalysisException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
