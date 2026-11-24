package com.agregator.transform;

import com.agregator.model.MacroIndicator;
import com.agregator.model.MovieData;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Testy jednostkowe (JUnit 5) dla klasy DataCleaner.
 *
 * Testowane scenariusze:
 *   - usuwanie duplikatow wskaznikow makro
 *   - imputacja brakujacej inflacji srednia
 *   - usuniecie outlierow inflacji > 1000%
 *   - usuwanie filmow z zerowym/null revenue
 *   - usuwanie duplikatow filmow
 *
 * Etap 5 – testy jednostkowe warstwy Transform.
 */
@DisplayName("DataCleaner – testy jednostkowe")
class DataCleanerTest {

    private DataCleaner cleaner;

    @BeforeEach
    void setUp() {
        cleaner = new DataCleaner();
    }

    // ================================================================
    // Testy MacroIndicator
    // ================================================================

    @Test
    @DisplayName("Powinien usunac duplikaty wskaznikow makro (ten sam year + countryCode)")
    void shouldRemoveMacroDuplicates() {
        MacroIndicator m1 = macro(2020, "PL", 2.5, 5.0, 1.0);
        MacroIndicator m2 = macro(2020, "PL", 2.5, 5.0, 1.0); // dokladny duplikat
        MacroIndicator m3 = macro(2021, "PL", 5.1, 5.5, 5.9);

        List<MacroIndicator> result = cleaner.cleanMacroIndicators(Arrays.asList(m1, m2, m3));

        assertEquals(2, result.size(),
            "Po usunieciu duplikatu powinny zostac dokladnie 2 rekordy");
    }

    @Test
    @DisplayName("Powinien uzupelnic brakujaca inflacje srednia z pozostalych lat")
    void shouldImputeMissingInflation() {
        // inflacje: 2.0 i 4.0 -> srednia = 3.0
        MacroIndicator m1 = macro(2019, "PL", 2.0, 4.0, 3.0);
        MacroIndicator m2 = macro(2020, "PL", null, 5.0, 1.0);  // brak inflacji
        MacroIndicator m3 = macro(2021, "PL", 4.0, 6.0, 5.0);

        List<MacroIndicator> result = cleaner.cleanMacroIndicators(Arrays.asList(m1, m2, m3));

        MacroIndicator year2020 = result.stream()
                .filter(m -> m.getYear().equals(2020))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Brak rekordu dla roku 2020"));

        assertNotNull(year2020.getInflationRate(),
            "Brakujaca inflacja powinna byc uzupelniona");
        assertEquals(0, bd(3.0).compareTo(year2020.getInflationRate()),
            "Imputowana inflacja powinna byc srednia: 3.0 (srednia z 2.0 i 4.0)");
    }

    @Test
    @DisplayName("Powinien uzupelnic wszystkie 3 brakujace pola srednia")
    void shouldImputeAllMissingFields() {
        // Wszystkie wskazniki: srednie = 3.0, 5.0, 2.0
        MacroIndicator m1 = macro(2019, "PL", 2.0, 4.0, 1.0);
        MacroIndicator m2 = macro(2020, "PL", null, null, null);  // wszystko null
        MacroIndicator m3 = macro(2021, "PL", 4.0, 6.0, 3.0);

        List<MacroIndicator> result = cleaner.cleanMacroIndicators(Arrays.asList(m1, m2, m3));

        MacroIndicator year2020 = result.stream()
                .filter(m -> m.getYear().equals(2020))
                .findFirst()
                .orElseThrow();

        assertNotNull(year2020.getInflationRate(),    "inflacja powinna byc uzupelniona");
        assertNotNull(year2020.getUnemploymentRate(), "bezrobocie powinno byc uzupelnione");
        assertNotNull(year2020.getGdpGrowthRate(),    "PKB powinno byc uzupelnione");
    }

    @Test
    @DisplayName("Imputacja nie powinna mieszac krajow ani wymyslac zera")
    void shouldImputePerCountry() {
        List<MacroIndicator> result = cleaner.cleanMacroIndicators(Arrays.asList(
                macro(2019, "PL", 2.0, null, 3.0),
                macro(2020, "PL", null, null, 1.0),
                macro(2019, "TR", 60.0, 10.0, 5.0)));

        assertEquals(0, bd(2.0).compareTo(result.get(1).getInflationRate()));
        assertNull(result.get(1).getUnemploymentRate(), "brak danych kraju -> null");
    }

    @Test
    @DisplayName("Powinien usunac outliery inflacji powyzej 1000%")
    void shouldRemoveInflationOutliers() {
        MacroIndicator normal  = macro(2020, "PL", 2.5, 5.0, 1.0);
        MacroIndicator outlier = macro(2021, "PL", 5000.0, 50.0, -10.0); // hiperinflacja

        List<MacroIndicator> result = cleaner.cleanMacroIndicators(Arrays.asList(normal, outlier));

        assertEquals(1, result.size(),
            "Outlier inflacji > 1000% powinien zostac usuniety");
        assertEquals(2020, result.get(0).getYear(),
            "Powinien pozostac rekord z roku 2020");
    }

    @Test
    @DisplayName("Pusta lista makro powinna zwrocic pusta liste")
    void shouldHandleEmptyMacroList() {
        List<MacroIndicator> result = cleaner.cleanMacroIndicators(List.of());
        assertTrue(result.isEmpty(), "Wynik dla pustej listy powinien byc pusty");
    }

    // ================================================================
    // Testy MovieData
    // ================================================================

    @Test
    @DisplayName("Powinien usunac filmy z zerowym przychodem")
    void shouldRemoveMoviesWithZeroRevenue() {
        MovieData validMovie = movie(2020, "Inception",   800_000_000L, 27205);
        MovieData zeroMovie  = movie(2020, "No Revenue",  0L,           99999);

        List<MovieData> result = cleaner.cleanMovies(Arrays.asList(validMovie, zeroMovie));

        assertEquals(1, result.size(), "Powinien zostac tylko film z revenue > 0");
        assertEquals("Inception", result.get(0).getTitle());
    }

    @Test
    @DisplayName("Powinien usunac filmy z null revenue")
    void shouldRemoveMoviesWithNullRevenue() {
        MovieData validMovie = movie(2020, "Dune", 400_000_000L, 438631);
        MovieData nullMovie  = new MovieData(2020, "Null Rev", null, 11111, 5.0, "en");

        List<MovieData> result = cleaner.cleanMovies(Arrays.asList(validMovie, nullMovie));

        assertEquals(1, result.size(), "Film z null revenue powinien zostac usuniely");
    }

    @Test
    @DisplayName("Powinien usunac duplikaty filmow (ten sam tmdbId)")
    void shouldRemoveMovieDuplicates() {
        MovieData m1 = movie(2020, "Avatar", 2_800_000_000L, 19995);
        MovieData m2 = movie(2020, "Avatar", 2_800_000_000L, 19995); // duplikat po tmdbId

        List<MovieData> result = cleaner.cleanMovies(Arrays.asList(m1, m2));

        assertEquals(1, result.size(), "Duplikat po tmdbId powinien zostac usuniety");
    }

    @Test
    @DisplayName("Powinien usunac filmy z pustym tytulm")
    void shouldRemoveMoviesWithBlankTitle() {
        MovieData valid = movie(2020, "Top Gun: Maverick", 1_491_000_000L, 361743);
        MovieData blank = new MovieData(2020, "   ", bd(100_000_000L), 55555, 10.0, "en");

        List<MovieData> result = cleaner.cleanMovies(Arrays.asList(valid, blank));

        assertEquals(1, result.size(), "Film z pustym tytulm powinien zostac usuniety");
    }

    // ================================================================
    // Metody pomocnicze – factory
    // ================================================================

    private MacroIndicator macro(int year, String country,
                                  Double infl, Double unemp, Double gdp) {
        return new MacroIndicator(
            year, country,
            infl  != null ? bd(infl)  : null,
            unemp != null ? bd(unemp) : null,
            gdp   != null ? bd(gdp)   : null
        );
    }

    private MovieData movie(int year, String title, long revenue, int tmdbId) {
        return new MovieData(year, title, bd(revenue), tmdbId, 90.0, "en");
    }

    private static BigDecimal bd(double val) {
        return BigDecimal.valueOf(val);
    }
}
