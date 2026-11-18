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
 * Wynik jest sortowany rosnaco po roku.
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
                .collect(Collectors.groupingBy(MovieData::getYear));

        List<AgregatedRecord> result = new ArrayList<>();

        for (MacroIndicator macro : macroIndicators) {
            AgregatedRecord record = new AgregatedRecord();
            record.setYear(macro.getYear());
            record.setCountryCode(macro.getCountryCode());

            // Kopiujemy wskazniki makro
            record.setInflationRate(macro.getInflationRate());
            record.setUnemploymentRate(macro.getUnemploymentRate());
            record.setGdpGrowthRate(macro.getGdpGrowthRate());

            // Pobieramy filmy z tego roku
            List<MovieData> yearMovies = moviesByYear
                    .getOrDefault(macro.getYear(), Collections.emptyList());

            if (yearMovies.isEmpty()) {
                log.warn("[Merger] Brak danych filmowych dla roku {}", macro.getYear());
                record.setTotalBoxOfficeUSD(BigDecimal.ZERO);
                record.setMoviesCount(0);
                record.setTopMovieTitle("N/A");
            } else {
                // Suma przychodow wszystkich filmow z tego roku
                BigDecimal totalRevenue = yearMovies.stream()
                        .map(MovieData::getRevenueUSD)
                        .filter(Objects::nonNull)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);

                // Film z najwyzszym przychodem (top box-office roku)
                MovieData topMovie = yearMovies.stream()
                        .filter(m -> m.getRevenueUSD() != null)
                        .max(Comparator.comparing(MovieData::getRevenueUSD))
                        .orElse(yearMovies.get(0));

                record.setTotalBoxOfficeUSD(totalRevenue.setScale(2, RoundingMode.HALF_UP));
                record.setMoviesCount(yearMovies.size());
                record.setTopMovieTitle(topMovie.getTitle());

                log.debug("[Merger] Rok {}: {} filmow | revenue={} USD | top='{}'",
                        macro.getYear(), yearMovies.size(),
                        totalRevenue.setScale(2, RoundingMode.HALF_UP), topMovie.getTitle());

            }

            result.add(record);
        }

        // Sortujemy rosnaco po roku
        result.sort(Comparator.comparing(AgregatedRecord::getYear));
        log.info("[Merger] Scalanie zakonczone: {} rekordow AgregatedRecord", result.size());
        return result;
    }
}
