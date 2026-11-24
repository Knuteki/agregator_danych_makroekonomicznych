package com.agregator.transform;

import com.agregator.model.AgregatedRecord;
import com.agregator.model.CultureSpending;
import com.agregator.model.LipstickEffect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Wylicza wskazniki potrzebne do oceny efektu szminki i sama ocene.
 *
 * Spowolnienie: spadek realnej konsumpcji na osobe LUB realnego PKB na osobe
 * LUB wzrost bezrobocia o co najmniej 0,5 pkt proc.
 *
 * Wydatki na "male przyjemnosci":
 *   kraj  – realne wydatki na uslugi kulturalne na osobe (Eurostat),
 *   swiat – realny box-office top N na osobe (TMDB), bo jest on globalny.
 *
 * Wynik pokazuje wspolwystepowanie zjawisk, a nie zwiazek przyczynowy.
 */
public class LipstickAnalyzer {

    private static final Logger log = LoggerFactory.getLogger(LipstickAnalyzer.class);

    static final String WORLD = "WLD";
    static final BigDecimal UNEMPLOYMENT_RISE = new BigDecimal("0.5");

    /**
     * Lata zaklocone zamknieciem kin. 2022 tez: wzrost liczony do zanizonego 2021
     * jest odbiciem po lockdownach.
     */
    static final Set<Integer> PANDEMIC_YEARS = Set.of(2020, 2021, 2022);

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal MILLION = BigDecimal.valueOf(1_000_000);
    private static final MathContext MC = MathContext.DECIMAL64;

    /**
     * Uzupelnia rekordy in-place. Lista powinna zawierac takze rok poprzedzajacy zakres,
     * inaczej pierwszy rok nie bedzie mial zmian rok do roku.
     *
     * @param usCpi indeks CPI USA (2010 = 100) wg roku – deflator kwot w USD
     */
    public void analyze(List<AgregatedRecord> records, List<CultureSpending> culture,
                        Map<Integer, BigDecimal> usCpi) {
        Map<String, CultureSpending> cultureByKey = new HashMap<>();
        culture.forEach(c -> cultureByKey.put(key(c.countryCode(), c.year()), c));

        Map<String, AgregatedRecord> byKey = new HashMap<>();
        records.forEach(r -> byKey.put(key(r.getCountryCode(), r.getYear()), r));

        // 1. Poziomy
        for (AgregatedRecord r : records) {
            CultureSpending c = cultureByKey.get(key(r.getCountryCode(), r.getYear()));
            if (c != null) {
                r.setCulturePerCapitaEUR(perCapita(c.nominal(), r.getPopulation()));
                r.setCultureRealPerCapitaEUR(perCapita(c.real(), r.getPopulation()));
                r.setCultureSharePct(percent(c.nominal(), c.totalNominal()));
            }
            BigDecimal cpi = usCpi.get(r.getYear());
            if (cpi != null && cpi.signum() > 0 && hasMovies(r)) {
                r.setBoxOfficeRealUSD(r.getTotalBoxOfficeUSD().multiply(HUNDRED)
                        .divide(cpi, 2, RoundingMode.HALF_UP));
            }
        }

        // 2. Zmiany rok do roku i ocena
        for (AgregatedRecord r : records) {
            AgregatedRecord prev = byKey.get(key(r.getCountryCode(), r.getYear() - 1));
            if (prev != null) addChanges(r, prev);
            r.setPandemicYear(PANDEMIC_YEARS.contains(r.getYear()));
            r.setEconomicSlowdown(slowdown(r));
            boolean world = WORLD.equals(r.getCountryCode());
            r.setLipstickBasis(world ? "BOX_OFFICE_SWIAT" : "KULTURA_KRAJ");
            r.setLipstickEffect(world ? assessWorld(r, prev) : assessCountry(r));
        }
        log.info("[Analyzer] Oceniono {} rekordow", records.size());
    }

    private void addChanges(AgregatedRecord r, AgregatedRecord prev) {
        // Wartosc uzupelniona srednia nie moze udawac wzrostu lub spadku bezrobocia
        if (!r.getImputedFields().contains("unemployment")
                && !prev.getImputedFields().contains("unemployment")) {
            r.setUnemploymentChange(minus(r.getUnemploymentRate(), prev.getUnemploymentRate()));
        }
        r.setCultureRealGrowthPct(growth(r.getCultureRealPerCapitaEUR(), prev.getCultureRealPerCapitaEUR()));
        r.setCultureShareChange(minus(r.getCultureSharePct(), prev.getCultureSharePct()));
        // Suma 10 filmow nie jest porownywalna z suma np. 9
        if (hasMovies(r) && r.getMoviesCount().equals(prev.getMoviesCount())) {
            r.setBoxOfficeRealGrowthPct(growth(r.getBoxOfficeRealUSD(), prev.getBoxOfficeRealUSD()));
        }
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

    private LipstickEffect assessCountry(AgregatedRecord r) {
        BigDecimal shareChange = r.getCultureShareChange();
        return assess(r, r.getCultureRealGrowthPct(),
                shareChange != null ? shareChange.signum() > 0 : null);
    }

    private LipstickEffect assessWorld(AgregatedRecord r, AgregatedRecord prev) {
        BigDecimal spending = null;
        if (prev != null && r.getBoxOfficeRealGrowthPct() != null) {
            spending = growth(divide(r.getBoxOfficeRealUSD(), r.getPopulation()),
                    divide(prev.getBoxOfficeRealUSD(), prev.getPopulation()));
        }
        BigDecimal consumption = r.getConsumptionPerCapitaGrowth();
        return assess(r, spending, spending != null && consumption != null
                ? spending.compareTo(consumption) > 0 : null);
    }

    /**
     * @param spendingGrowth  realna zmiana wydatkow na osobe (%)
     * @param gainedInBudget  czy wydatki zyskaly wzgledem calej konsumpcji (null = nie wiadomo)
     */
    private LipstickEffect assess(AgregatedRecord r, BigDecimal spendingGrowth, Boolean gainedInBudget) {
        if (Boolean.TRUE.equals(r.getPandemicYear()))  return LipstickEffect.PANDEMIA;
        if (Boolean.FALSE.equals(r.getEconomicSlowdown())) return LipstickEffect.BRAK_SPOWOLNIENIA;
        if (r.getEconomicSlowdown() == null || spendingGrowth == null) return LipstickEffect.BRAK_DANYCH;
        if (spendingGrowth.signum() > 0) return LipstickEffect.TAK;
        if (gainedInBudget == null) return LipstickEffect.BRAK_DANYCH;
        return gainedInBudget ? LipstickEffect.CZESCIOWY : LipstickEffect.NIE;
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
