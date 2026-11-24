package com.agregator.transform;

import com.agregator.model.AgregatedRecord;
import com.agregator.model.MacroIndicator;
import com.agregator.model.MovieData;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Testy jednostkowe (JUnit 5) dla klasy DataMerger.
 *
 * Testowane scenariusze:
 *   - sumowanie przychodow filmow dla danego roku
 *   - wybor top-film (najwyzszy revenue)
 *   - obsluga braku filmow dla roku (N/A)
 *   - sortowanie wynikow rosnaco po roku
 *   - poprawne przepisanie wskaznikow makro
 *
 * Etap 5 – testy jednostkowe warstwy Transform.
 */
@DisplayName("DataMerger – testy jednostkowe")
class DataMergerTest {

    private DataMerger merger;

    @BeforeEach
    void setUp() {
        merger = new DataMerger();
    }

    @Test
    @DisplayName("Powinien poprawnie zsumowac przychody filmow dla danego roku")
    void shouldSumBoxOfficeByYear() {
        MacroIndicator macro = macro(2020, "PL", 2.5, 5.0, 1.0);

        MovieData film1 = movie(2020, "Film A", 500_000_000L, 1);
        MovieData film2 = movie(2020, "Film B", 300_000_000L, 2);
        MovieData film3 = movie(2020, "Film C", 200_000_000L, 3);

        List<AgregatedRecord> result = merger.merge(
                List.of(macro),
                Arrays.asList(film1, film2, film3));

        assertEquals(1, result.size());
        AgregatedRecord rec = result.get(0);
        assertEquals(2020, rec.getYear());
        // Suma: 500M + 300M + 200M = 1 000 000 000 USD
        assertEquals(0, bd(1_000_000_000L).compareTo(rec.getTotalBoxOfficeUSD()),
            "Suma revenue powinna wynosic 1 000 000 000 USD");
        assertEquals(3, rec.getMoviesCount(),
            "Liczba filmow powinna byc 3");
    }

    @Test
    @DisplayName("Powinien wybrac film z najwyzszym przychodem jako topMovieTitle")
    void shouldSelectTopMovieByRevenue() {
        MacroIndicator macro = macro(2019, "PL", 2.0, 4.0, 3.0);

        MovieData low  = movie(2019, "Maly Film",   100_000_000L, 10);
        MovieData high = movie(2019, "Blockbuster", 900_000_000L, 20);
        MovieData mid  = movie(2019, "Sredni Film", 400_000_000L, 30);

        List<AgregatedRecord> result = merger.merge(
                List.of(macro),
                Arrays.asList(low, high, mid));

        assertEquals("Blockbuster", result.get(0).getTopMovieTitle(),
            "Top film powinien byc 'Blockbuster' (najwyzszy revenue)");
        assertEquals(0, bd(900_000_000L).compareTo(result.get(0).getTopMovieRevenueUSD()),
            "Przychod top filmu, a nie suma");
    }

    @Test
    @DisplayName("Powinien ustawic N/A i 0 USD gdy brak filmow dla roku")
    void shouldHandleMissingMovieDataForYear() {
        MacroIndicator macro = macro(2022, "PL", 14.4, 5.1, 5.3);

        List<AgregatedRecord> result = merger.merge(
                List.of(macro),
                Collections.emptyList());

        assertEquals(1, result.size());
        AgregatedRecord rec = result.get(0);
        assertEquals("N/A", rec.getTopMovieTitle(),
            "Brak filmow -> topMovieTitle = 'N/A'");
        assertEquals(0, BigDecimal.ZERO.compareTo(rec.getTotalBoxOfficeUSD()),
            "Brak filmow -> totalBoxOfficeUSD = 0");
        assertEquals(0, rec.getMoviesCount(),
            "Brak filmow -> moviesCount = 0");
    }

    @Test
    @DisplayName("Wyniki powinny byc posortowane rosnaco po roku")
    void shouldReturnRecordsSortedByYearAscending() {
        MacroIndicator m2021 = macro(2021, "PL", 5.1, 5.5, 5.9);
        MacroIndicator m2019 = macro(2019, "PL", 2.0, 4.0, 3.0);
        MacroIndicator m2020 = macro(2020, "PL", 2.5, 5.0, 1.0);

        // Podajemy makro w losowej kolejnosci
        List<AgregatedRecord> result = merger.merge(
                Arrays.asList(m2021, m2019, m2020),
                List.of(movie(2020, "Film 2020", 500_000_000L, 1)));

        assertEquals(2019, result.get(0).getYear(), "Pierwszy powinien byc 2019");
        assertEquals(2020, result.get(1).getYear(), "Drugi powinien byc 2020");
        assertEquals(2021, result.get(2).getYear(), "Trzeci powinien byc 2021");
    }

    @Test
    @DisplayName("Powinien poprawnie przepisac wskazniki makro do rekordu")
    void shouldCopyMacroIndicatorsToRecord() {
        MacroIndicator macro = macro(2023, "PL", 11.4, 5.0, 2.1);

        List<AgregatedRecord> result = merger.merge(
                List.of(macro),
                Collections.emptyList());

        AgregatedRecord rec = result.get(0);
        assertEquals("PL",  rec.getCountryCode());
        assertEquals(2023,  rec.getYear());
        assertEquals(0, bd(11.4).compareTo(rec.getInflationRate()),  "Inflacja");
        assertEquals(0, bd(5.0) .compareTo(rec.getUnemploymentRate()), "Bezrobocie");
        assertEquals(0, bd(2.1) .compareTo(rec.getGdpGrowthRate()),  "PKB");
    }

    @Test
    @DisplayName("Powinien zachowac kod kazdego kraju i sortowac po roku oraz kraju")
    void shouldKeepCountryCodes() {
        List<AgregatedRecord> result = merger.merge(
                List.of(macro(2020, "US", 1, 1, 1), macro(2020, "DE", 2, 2, 2), macro(2019, "US", 3, 3, 3)),
                List.of(movie(2020, "Film", 100L, 1)));

        assertEquals(List.of("2019US", "2020DE", "2020US"),
                result.stream().map(r -> r.getYear() + r.getCountryCode()).toList());
    }

    @Test
    @DisplayName("Pusta lista makro powinna zwrocic pusta liste")
    void shouldReturnEmptyListForEmptyMacro() {
        List<AgregatedRecord> result = merger.merge(
                Collections.emptyList(),
                List.of(movie(2020, "Avatar", 2_800_000_000L, 19995)));

        assertTrue(result.isEmpty(),
            "Pusta lista makro -> pusta lista wynikowa");
    }

    // ================================================================
    // Metody pomocnicze – factory
    // ================================================================

    private MacroIndicator macro(int year, String country,
                                  double infl, double unemp, double gdp) {
        return new MacroIndicator(year, country, bd(infl), bd(unemp), bd(gdp));
    }

    private MovieData movie(int year, String title, long revenue, int tmdbId) {
        return new MovieData(year, title, bd(revenue), tmdbId, 90.0, "en");
    }

    private static BigDecimal bd(double val) {
        return BigDecimal.valueOf(val);
    }
}
