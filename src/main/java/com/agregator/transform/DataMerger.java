package com.agregator.transform;

import com.agregator.model.AgregatedRecord;
import com.agregator.model.MacroIndicator;
import com.agregator.model.MovieData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Warstwa Transform – scalanie danych makroekonomicznych z danymi box-office.
 *
 * Algorytm Merge:
 *   Klucz laczenia = year (rok)
 *   Dla kazdego roku z listy MacroIndicator:
 *     - szukamy pasujacych filmow (MovieData) po tym samym roku
 *     - sumujemy ich przychody (totalBoxOfficeUSD)
 *     - wybieramy film z najwyzszym revenue jako topMovieTitle
 *     - tworzymy AgregatedRecord ze wszystkimi danymi
 *
 * Wynik jest sortowany rosnaco po roku i kraju.
 *
 * Etap 3 – warstwa Transform.
 */
public class DataMerger {

    private static final Logger log = LoggerFactory.getLogger(DataMerger.class);

    /**
     * Laczy wskazniki makroekonomiczne z danymi box-office filmow.
     *
     * @param macroIndicators wyczyszczona lista MacroIndicator
     * @param movies          wyczyszczona lista MovieData
     * @return lista AgregatedRecord posortowana rosnaco po roku, gotowa do Load
     */
    public List<AgregatedRecord> merge(List<MacroIndicator> macroIndicators,
                                       List<MovieData> movies) {
        log.info("[Merger] Scalanie {} rekordow makro z {} filmami...",
                macroIndicators.size(), movies.size());

        // Grupujemy filmy po roku: Map<Year, List<MovieData>>
        Map<Integer, List<MovieData>> moviesByYear = movies.stream()
                .filter(m -> m.getYear() != null)
                .collect(Collectors.groupingBy(MovieData::getYear));

        Map<Integer, YearMovies> statsByYear = new HashMap<>();
        List<AgregatedRecord> result = new ArrayList<>();

        for (MacroIndicator macro : macroIndicators) {
            AgregatedRecord record = new AgregatedRecord();
            record.setYear(macro.getYear());
            record.setCountryCode(macro.getCountryCode());

            // Kopiujemy wskazniki makro
            record.setInflationRate(round(macro.getInflationRate()));
            record.setUnemploymentRate(round(macro.getUnemploymentRate()));
            record.setGdpGrowthRate(round(macro.getGdpGrowthRate()));

            record.setGdpPerCapitaGrowth(round(macro.getGdpPerCapitaGrowth()));
            record.setConsumptionPerCapitaGrowth(round(macro.getConsumptionPerCapitaGrowth()));
            record.setPopulation(macro.getPopulation());
            record.setImputedFields(macro.getImputedFields());

            // Box-office jest globalny – liczymy go raz na rok, nie raz na kraj
            YearMovies movieStats = statsByYear.computeIfAbsent(macro.getYear(),
                    y -> summarize(y, moviesByYear.getOrDefault(y, Collections.emptyList())));
            record.setTotalBoxOfficeUSD(movieStats.total());
            record.setMoviesCount(movieStats.count());
            record.setTopMovieTitle(movieStats.topTitle());
            record.setTopMovieRevenueUSD(movieStats.topRevenue());

            result.add(record);
        }

        // Sortujemy rosnaco po roku, a w obrebie roku po kraju
        result.sort(Comparator.comparing(AgregatedRecord::getYear)
                .thenComparing(AgregatedRecord::getCountryCode,
                        Comparator.nullsLast(Comparator.naturalOrder())));
        log.info("[Merger] Scalanie zakonczone: {} rekordow AgregatedRecord", result.size());
        return result;
    }

    private record YearMovies(BigDecimal total, int count, String topTitle, BigDecimal topRevenue) {}

    private static YearMovies summarize(Integer year, List<MovieData> movies) {
        Optional<MovieData> top = movies.stream()
                .filter(m -> m.getRevenueUSD() != null)
                .max(Comparator.comparing(MovieData::getRevenueUSD));
        if (top.isEmpty()) {
            log.warn("[Merger] Brak danych filmowych dla roku {}", year);
            return new YearMovies(BigDecimal.ZERO, 0, "N/A", null);
        }
        BigDecimal total = movies.stream()
                .map(MovieData::getRevenueUSD)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);
        log.debug("[Merger] Rok {}: {} filmow | revenue={} USD | top='{}'",
                year, movies.size(), total, top.get().getTitle());
        return new YearMovies(total, movies.size(), top.get().getTitle(),
                top.get().getRevenueUSD().setScale(2, RoundingMode.HALF_UP));
    }

    /** Zaokragla do 4 miejsc – jak kolumny NUMBER(10,4) w Oracle. */
    private static BigDecimal round(BigDecimal value) {
        return value != null ? value.setScale(4, RoundingMode.HALF_UP) : null;
    }
}
