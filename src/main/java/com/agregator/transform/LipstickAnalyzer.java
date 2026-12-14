package com.agregator.transform;

import com.agregator.model.AgregatedRecord;
import com.agregator.model.EconomicEvent;
import com.agregator.model.EventType;
import com.agregator.model.HouseholdSpending;
import com.agregator.model.LipstickEffect;
import com.agregator.model.SpendingCategory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Wylicza wskazniki potrzebne do oceny efektu szminki i sama ocene.
 *
 * Spowolnienie: spadek realnej konsumpcji na osobe LUB realnego PKB na osobe
 * LUB wzrost bezrobocia o co najmniej 0,5 pkt proc.
 *
 * Oceniane wydatki na "male przyjemnosci":
 *   kraj  – realne wydatki na uslugi kulturalne na osobe (Eurostat),
 *   swiat – realny box-office top N na osobe (TMDB), bo jest on globalny.
 *
 * Wzrost porownywany jest ze zwyklym tempem tego samego kraju: mediana z lat bez
 * spowolnienia i bez pandemii (co najmniej {@value #MIN_NORMAL_YEARS} takich lat).
 * Tak samo liczone sa odchylenia dla kategorii z {@link SpendingCategory}.
 *
 * Lata sa oznaczane wydarzeniami z events.csv. Wojna na terenie kraju wylacza rok z oceny
 * i ze zwyklego tempa; pozostale wydarzenia sluza tylko do porownania wynikow.
 *
 * Wynik pokazuje wspolwystepowanie zjawisk, a nie zwiazek przyczynowy.
 */
public class LipstickAnalyzer {

    private static final Logger log = LoggerFactory.getLogger(LipstickAnalyzer.class);

    static final String WORLD = "WLD";
    static final int MIN_NORMAL_YEARS = 5;
    static final BigDecimal UNEMPLOYMENT_RISE = new BigDecimal("0.5");

    /**
     * Lata zaklocone zamknieciem kin. 2022 tez: wzrost liczony do zanizonego 2021
     * jest odbiciem po lockdownach.
     */
    static final Set<Integer> PANDEMIC_YEARS = Set.of(2020, 2021, 2022);

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal MILLION = BigDecimal.valueOf(1_000_000);
    private static final MathContext MC = MathContext.DECIMAL64;

    private final List<EconomicEvent> events;

    public LipstickAnalyzer() {
        this(EventCatalog.load());
    }

    LipstickAnalyzer(List<EconomicEvent> events) {
        this.events = events;
    }

    /**
     * Uzupelnia rekordy in-place. Lista powinna zawierac takze rok poprzedzajacy zakres,
     * inaczej pierwszy rok nie bedzie mial zmian rok do roku.
     *
     * @param usCpi indeks CPI USA (2010 = 100) wg roku – deflator kwot w USD
     */
    public void analyze(List<AgregatedRecord> records, List<HouseholdSpending> spending,
                        Map<Integer, BigDecimal> usCpi) {
        Map<String, HouseholdSpending> spendingByKey = new HashMap<>();
        spending.forEach(c -> spendingByKey.put(key(c.countryCode(), c.year()), c));

        Map<String, AgregatedRecord> byKey = new HashMap<>();
        records.forEach(r -> byKey.put(key(r.getCountryCode(), r.getYear()), r));

        // 1. Poziomy
        for (AgregatedRecord r : records) {
            HouseholdSpending c = spendingByKey.get(key(r.getCountryCode(), r.getYear()));
            if (c != null) {
                r.setCulturePerCapitaEUR(perCapita(c.nominal(), r.getPopulation()));
                r.setCultureRealPerCapitaEUR(perCapita(c.real(), r.getPopulation()));
                r.setCultureSharePct(percent(c.nominal(), c.totalNominal()));
                c.otherReal().forEach((category, millions) -> {
                    BigDecimal value = perCapita(millions, r.getPopulation());
                    if (value != null) r.getCategoryRealPerCapita().put(category, value);
                });
            }
            BigDecimal cpi = usCpi.get(r.getYear());
            if (cpi != null && cpi.signum() > 0 && hasMovies(r)) {
                r.setBoxOfficeRealUSD(r.getTotalBoxOfficeUSD().multiply(HUNDRED)
                        .divide(cpi, 2, RoundingMode.HALF_UP));
            }
        }

        // 2. Zmiany rok do roku i spowolnienia
        for (AgregatedRecord r : records) {
            AgregatedRecord prev = byKey.get(key(r.getCountryCode(), r.getYear() - 1));
            if (prev != null) addChanges(r, prev);
            r.setPandemicYear(PANDEMIC_YEARS.contains(r.getYear()));
            tagEvent(r);
            r.setEconomicSlowdown(slowdown(r));
            r.setLipstickBasis(WORLD.equals(r.getCountryCode()) ? "BOX_OFFICE_SWIAT" : "KULTURA_KRAJ");
        }

        // 3. Porownanie ze zwyklym tempem kraju i ocena
        records.stream()
                .collect(Collectors.groupingBy(AgregatedRecord::getCountryCode))
                .values().forEach(this::assessCountrySeries);
        log.info("[Analyzer] Oceniono {} rekordow", records.size());
    }

    /** Przy kilku wydarzeniach nazwy sa laczone, a wojna w kraju ma pierwszenstwo. */
    private void tagEvent(AgregatedRecord r) {
        List<EconomicEvent> matching = events.stream()
                .filter(e -> e.applies(r.getCountryCode(), r.getYear()))
                .sorted(Comparator.comparing(EconomicEvent::type))
                .toList();
        if (matching.isEmpty()) return;
        r.setEventType(matching.get(0).type());
        r.setEventName(matching.stream().map(EconomicEvent::name).collect(Collectors.joining(" + ")));
    }

    private void addChanges(AgregatedRecord r, AgregatedRecord prev) {
        if (!r.getImputedFields().contains("unemployment")
                && !prev.getImputedFields().contains("unemployment")) {
            r.setUnemploymentChange(minus(r.getUnemploymentRate(), prev.getUnemploymentRate()));
        }
        r.setCultureRealGrowthPct(growth(r.getCultureRealPerCapitaEUR(), prev.getCultureRealPerCapitaEUR()));
        r.setCultureShareChange(minus(r.getCultureSharePct(), prev.getCultureSharePct()));
        r.getCategoryRealPerCapita().forEach((category, value) -> {
            BigDecimal change = growth(value, prev.getCategoryRealPerCapita().get(category));
            if (change != null) r.getCategoryGrowth().put(category, change);
        });
        if (hasMovies(r) && r.getMoviesCount().equals(prev.getMoviesCount())) {
            r.setBoxOfficeRealGrowthPct(growth(r.getBoxOfficeRealUSD(), prev.getBoxOfficeRealUSD()));
        }
        if (WORLD.equals(r.getCountryCode())) {
            if (r.getBoxOfficeRealGrowthPct() != null) {
                r.setAssessedGrowthPct(growth(divide(r.getBoxOfficeRealUSD(), r.getPopulation()),
                        divide(prev.getBoxOfficeRealUSD(), prev.getPopulation())));
            }
        } else {
            r.setAssessedGrowthPct(r.getCultureRealGrowthPct());
        }
    }

    /** Liczy zwykle tempo i odchylenia dla wszystkich lat jednego kraju, potem ocenia kazdy rok. */
    private void assessCountrySeries(List<AgregatedRecord> series) {
        List<AgregatedRecord> normal = series.stream()
                .filter(r -> Boolean.FALSE.equals(r.getEconomicSlowdown())
                        && !Boolean.TRUE.equals(r.getPandemicYear())
                        && r.getEventType() != EventType.WOJNA_W_KRAJU)
                .toList();

        BigDecimal usual = usual(normal, AgregatedRecord::getAssessedGrowthPct);
        BigDecimal usualGap = usual(normal, LipstickAnalyzer::gapToConsumption);
        Map<SpendingCategory, BigDecimal> usualByCategory = new HashMap<>();
        for (SpendingCategory category : SpendingCategory.values()) {
            usualByCategory.put(category, usual(normal, r -> r.getCategoryGrowth().get(category)));
        }

        for (AgregatedRecord r : series) {
            r.setUsualGrowthPct(usual);
            r.setExcessGrowthPp(minus(r.getAssessedGrowthPct(), usual));
            r.setRelativeExcessPp(minus(gapToConsumption(r), usualGap));
            for (SpendingCategory category : SpendingCategory.values()) {
                BigDecimal excess = minus(r.getCategoryGrowth().get(category), usualByCategory.get(category));
                if (excess != null) r.getCategoryExcess().put(category, excess);
            }
            BigDecimal culture = WORLD.equals(r.getCountryCode()) ? null : r.getExcessGrowthPp();
            r.setSmallPleasuresExcessPp(mean(Stream.concat(Stream.of(culture), categories(r, true))));
            r.setBigPurchasesExcessPp(mean(categories(r, false)));
            r.setLipstickEffect(assess(r));
        }
    }

    private static Stream<BigDecimal> categories(AgregatedRecord r, boolean smallPleasures) {
        return Stream.of(SpendingCategory.values())
                .filter(c -> c.smallPleasure() == smallPleasures)
                .map(c -> r.getCategoryExcess().get(c));
    }

    /** @return null, gdy dane nie wystarczaja do rozstrzygniecia */
    static Boolean slowdown(AgregatedRecord r) {
        BigDecimal consumption = r.getConsumptionPerCapitaGrowth();
        BigDecimal gdp = r.getGdpPerCapitaGrowth();
        BigDecimal unemployment = r.getUnemploymentChange();

        if (consumption != null && consumption.signum() < 0) return true;
        if (gdp != null && gdp.signum() < 0) return true;
        if (unemployment != null && unemployment.compareTo(UNEMPLOYMENT_RISE) >= 0) return true;
        return consumption != null && gdp != null && unemployment != null ? false : null;
    }

    private LipstickEffect assess(AgregatedRecord r) {
        if (r.getEventType() == EventType.WOJNA_W_KRAJU) return LipstickEffect.WOJNA;
        if (Boolean.TRUE.equals(r.getPandemicYear()))  return LipstickEffect.PANDEMIA;
        if (Boolean.FALSE.equals(r.getEconomicSlowdown())) return LipstickEffect.BRAK_SPOWOLNIENIA;
        BigDecimal growth = r.getAssessedGrowthPct();
        BigDecimal excess = r.getExcessGrowthPp();
        if (r.getEconomicSlowdown() == null || growth == null || excess == null) return LipstickEffect.BRAK_DANYCH;
        if (growth.signum() > 0 && excess.signum() > 0) return LipstickEffect.TAK;
        BigDecimal relative = r.getRelativeExcessPp();
        if (relative == null) return LipstickEffect.BRAK_DANYCH;
        return relative.signum() > 0 ? LipstickEffect.CZESCIOWY : LipstickEffect.NIE;
    }

    private static BigDecimal gapToConsumption(AgregatedRecord r) {
        return minus(r.getAssessedGrowthPct(), r.getConsumptionPerCapitaGrowth());
    }

    /** Mediana z lat zwyklych; null, gdy jest ich za malo. */
    private static BigDecimal usual(List<AgregatedRecord> normal, Function<AgregatedRecord, BigDecimal> value) {
        List<BigDecimal> values = new ArrayList<>(normal.stream().map(value).filter(Objects::nonNull).toList());
        if (values.size() < MIN_NORMAL_YEARS) return null;
        values.sort(null);
        int middle = values.size() / 2;
        return values.size() % 2 == 1 ? values.get(middle)
                : scale4(values.get(middle - 1).add(values.get(middle)).divide(BigDecimal.valueOf(2), MC));
    }

    private static BigDecimal mean(Stream<BigDecimal> values) {
        List<BigDecimal> present = values.filter(Objects::nonNull).toList();
        if (present.isEmpty()) return null;
        BigDecimal sum = present.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        return scale4(sum.divide(BigDecimal.valueOf(present.size()), MC));
    }

    // ----------------------------------------------------------------
    // Arytmetyka odporna na null
    // ----------------------------------------------------------------

    private static boolean hasMovies(AgregatedRecord r) {
        return r.getMoviesCount() != null && r.getMoviesCount() > 0 && r.getTotalBoxOfficeUSD() != null;
    }

    private static BigDecimal divide(BigDecimal a, BigDecimal b) {
        return a == null || b == null || b.signum() == 0 ? null : a.divide(b, MC);
    }

    private static BigDecimal scale4(BigDecimal v) {
        return v == null ? null : v.setScale(4, RoundingMode.HALF_UP);
    }

    private static BigDecimal perCapita(BigDecimal millions, BigDecimal population) {
        return scale4(divide(millions == null ? null : millions.multiply(MILLION), population));
    }

    private static BigDecimal percent(BigDecimal part, BigDecimal whole) {
        return scale4(divide(part == null ? null : part.multiply(HUNDRED), whole));
    }

    private static BigDecimal growth(BigDecimal now, BigDecimal before) {
        return now == null ? null : percent(minus(now, before), before);
    }

    private static BigDecimal minus(BigDecimal a, BigDecimal b) {
        return a == null || b == null ? null : a.subtract(b);
    }

    private static String key(String country, Integer year) {
        return country + "|" + year;
    }
}
