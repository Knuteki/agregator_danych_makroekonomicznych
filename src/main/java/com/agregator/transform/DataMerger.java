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

public class DataMerger {
    private static final Logger log = LoggerFactory.getLogger(DataMerger.class);

    public List<AgregatedRecord> merge(List<MacroIndicator> macroIndicators,
                                       List<MovieData> movies) {
        log.info("[Merger] Scalanie {} rekordow makro z {} filmami...",
                macroIndicators.size(), movies.size());

        Map<Integer, List<MovieData>> moviesByYear = movies.stream()
                .filter(m -> m.getYear() != null)
                .collect(Collectors.groupingBy(MovieData::getYear));

        Map<Integer, YearMovies> statsByYear = new HashMap<>();
        List<AgregatedRecord> result = new ArrayList<>();

        for (MacroIndicator macro : macroIndicators) {
            AgregatedRecord record = new AgregatedRecord();
            record.setYear(macro.getYear());
            record.setCountryCode(macro.getCountryCode());

            record.setInflationRate(round(macro.getInflationRate()));
            record.setUnemploymentRate(round(macro.getUnemploymentRate()));
            record.setGdpGrowthRate(round(macro.getGdpGrowthRate()));

            record.setGdpPerCapitaGrowth(round(macro.getGdpPerCapitaGrowth()));
            record.setConsumptionPerCapitaGrowth(round(macro.getConsumptionPerCapitaGrowth()));
            record.setPopulation(macro.getPopulation());
            record.setImputedFields(macro.getImputedFields());

            YearMovies movieStats = statsByYear.computeIfAbsent(macro.getYear(),
                    y -> summarize(y, moviesByYear.getOrDefault(y, Collections.emptyList())));
            record.setTotalBoxOfficeUSD(movieStats.total());
            record.setMoviesCount(movieStats.count());
            record.setTopMovieTitle(movieStats.topTitle());
            record.setTopMovieRevenueUSD(movieStats.topRevenue());

            result.add(record);
        }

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

    private static BigDecimal round(BigDecimal value) {
        return value != null ? value.setScale(4, RoundingMode.HALF_UP) : null;
    }
}
