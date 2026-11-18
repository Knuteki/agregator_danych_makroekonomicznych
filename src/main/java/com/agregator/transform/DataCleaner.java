package com.agregator.transform;

import com.agregator.model.MacroIndicator;
import com.agregator.model.MovieData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Warstwa Transform – czyszczenie i standaryzacja danych przed scalaniem.
 *
 * Operacje wykonywane na danych makro (MacroIndicator):
 *   1. Usuwanie duplikatow (distinct by year + countryCode)
 *   2. Usuwanie oczywistych outlierow inflacji (> 1000% = hiperinflacja)
 *   3. Uzupelnianie brakujacych wartosci (null) przez global mean imputation
 *
 * Operacje wykonywane na danych filmowych (MovieData):
 *   1. Usuwanie duplikatow (distinct by tmdbId)
 *   2. Usuwanie filmow z zerowym lub null revenue
 *   3. Usuwanie filmow bez tytulu
 *
 * Etap 3 – warstwa Transform.
 */
public class DataCleaner {

    private static final Logger log = LoggerFactory.getLogger(DataCleaner.class);

    /** Prog outlierow dla inflacji – powyzej tej wartosci to hiperinflacja */
    static final double INFLATION_OUTLIER_THRESHOLD = 1000.0;

    // ================================================================
    // Czyszczenie MacroIndicator
    // ================================================================

    /**
     * Czysci i standaryzuje liste wskaznikow makroekonomicznych.
     *
     * @param indicators surowa lista z API (moze zawierac duplikaty i null-e)
     * @return wyczyszczona lista gotowa do Merge
     */
    public List<MacroIndicator> cleanMacroIndicators(List<MacroIndicator> indicators) {
        log.info("[Cleaner] Czyszczenie {} rekordow makro...", indicators.size());

        // Krok 1: usun duplikaty (equals opiera sie na year + countryCode)
        List<MacroIndicator> deduped = indicators.stream()
                .distinct()
                .collect(Collectors.toCollection(ArrayList::new));
        int dupCount = indicators.size() - deduped.size();
        if (dupCount > 0) {
            log.info("[Cleaner] Usunieto {} duplikatow makro", dupCount);
        }

        // Krok 2: usun outliery inflacji (hiperinflacja > 1000%)
        List<MacroIndicator> clipped = deduped.stream()
                .filter(m -> m.getInflationRate() == null
                          || m.getInflationRate().doubleValue() < INFLATION_OUTLIER_THRESHOLD)
                .collect(Collectors.toCollection(ArrayList::new));
        int outlierCount = deduped.size() - clipped.size();
        if (outlierCount > 0) {
            log.warn("[Cleaner] Usunieto {} outlierow inflacji (> {}%)",
                    outlierCount, INFLATION_OUTLIER_THRESHOLD);
        }

        // Krok 3: uzupelnij wartosci null srednia (mean imputation)
        imputeMacroNulls(clipped);

        log.info("[Cleaner] Po czyszczeniu makro: {} rekordow", clipped.size());
        return clipped;
    }

    /**
     * Uzupelnia null-e w polach inflacji / bezrobocia / PKB
     * uzywajac sredniej globalnej (Global Mean Imputation).
     * Metoda modyfikuje liste in-place.
     */
    private void imputeMacroNulls(List<MacroIndicator> indicators) {
        BigDecimal avgInflation    = computeAverage(indicators, "inflation");
        BigDecimal avgUnemployment = computeAverage(indicators, "unemployment");
        BigDecimal avgGdp          = computeAverage(indicators, "gdp");

        for (MacroIndicator m : indicators) {
            if (m.getInflationRate() == null) {
                m.setInflationRate(avgInflation);
                log.debug("[Cleaner] Imputacja inflacji rok={} -> {}", m.getYear(), avgInflation);
            }
            if (m.getUnemploymentRate() == null) {
                m.setUnemploymentRate(avgUnemployment);
                log.debug("[Cleaner] Imputacja bezrobocia rok={} -> {}", m.getYear(), avgUnemployment);
            }
            if (m.getGdpGrowthRate() == null) {
                m.setGdpGrowthRate(avgGdp);
                log.debug("[Cleaner] Imputacja PKB rok={} -> {}", m.getYear(), avgGdp);
            }
        }
    }

    /**
     * Oblicza srednia dla wybranego pola z listy MacroIndicator (pomija null-e).
     *
     * @param field "inflation" | "unemployment" | "gdp"
     * @return srednia lub BigDecimal.ZERO jesli brak danych
     */
    private BigDecimal computeAverage(List<MacroIndicator> indicators, String field) {
        List<BigDecimal> values = indicators.stream()
                .map(m -> {
                    if ("inflation".equals(field))    return m.getInflationRate();
                    if ("unemployment".equals(field)) return m.getUnemploymentRate();
                    if ("gdp".equals(field))          return m.getGdpGrowthRate();
                    return null;
                })
                .filter(v -> v != null)
                .collect(java.util.stream.Collectors.toList());

        if (values.isEmpty()) return BigDecimal.ZERO;

        BigDecimal sum = values.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        return sum.divide(BigDecimal.valueOf(values.size()), 4, RoundingMode.HALF_UP);
    }

    // ================================================================
    // Czyszczenie MovieData
    // ================================================================

    /**
     * Czysci i standaryzuje liste danych filmowych.
     *
     * @param movies surowa lista z TMDB API
     * @return wyczyszczona lista gotowa do Merge
     */
    public List<MovieData> cleanMovies(List<MovieData> movies) {
        log.info("[Cleaner] Czyszczenie {} rekordow filmowych...", movies.size());

        List<MovieData> cleaned = movies.stream()
                .distinct()   // usuwa duplikaty po tmdbId (equals/hashCode)
                .filter(m -> m.getRevenueUSD() != null
                          && m.getRevenueUSD().compareTo(BigDecimal.ZERO) > 0)
                .filter(m -> m.getTitle() != null && !m.getTitle().isBlank())
                .collect(Collectors.toCollection(ArrayList::new));

        int removed = movies.size() - cleaned.size();
        if (removed > 0) {
            log.info("[Cleaner] Usunieto {} rekordow filmowych (duplikaty / brak revenue)", removed);
        }

        log.info("[Cleaner] Po czyszczeniu filmow: {} rekordow", cleaned.size());
        return cleaned;
    }
}
