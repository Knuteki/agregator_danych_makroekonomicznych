package com.agregator.transform;

import com.agregator.model.AgregatedRecord;
import com.agregator.model.EventType;
import com.agregator.model.HouseholdSpending;
import com.agregator.model.LipstickEffect;
import com.agregator.model.SpendingCategory;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.agregator.model.LipstickEffect.*;
import static org.junit.jupiter.api.Assertions.*;

class LipstickAnalyzerTest {
    private static final int SLOWDOWN_YEAR = 2009;

    private static BigDecimal bd(double v) { return BigDecimal.valueOf(v); }

    private static BigDecimal compound(double base, double pct, int years) {
        return bd(base * Math.pow(1 + pct / 100, years)).setScale(6, RoundingMode.HALF_UP);
    }

    private static AgregatedRecord rec(String country, int year, Double consumption, double gdp,
                                       double unemployment, BigDecimal boxOffice) {
        AgregatedRecord r = new AgregatedRecord(year, country, null, bd(unemployment), null,
                boxOffice, 10, "F");
        r.setConsumptionPerCapitaGrowth(consumption == null ? null : bd(consumption));
        r.setGdpPerCapitaGrowth(bd(gdp));
        r.setPopulation(bd(1_000_000));
        return r;
    }

    private static HouseholdSpending spending(int year, BigDecimal real, double total,
                                              BigDecimal cars, BigDecimal care) {
        return new HouseholdSpending("PL", year, real, real, bd(total),
                Map.of(SpendingCategory.CARS, cars, SpendingCategory.PERSONAL_CARE, care));
    }

    private static AgregatedRecord analyze(int first, Double consumption, double unemployment,
                                           double cultureGrowth, double carsGrowth, double careGrowth) {
        List<AgregatedRecord> records = new ArrayList<>();
        List<HouseholdSpending> spending = new ArrayList<>();
        for (int year = first; year < SLOWDOWN_YEAR; year++) {
            int n = year - first;
            records.add(rec("PL", year, 2.0, 1, 5, bd(100)));
            spending.add(spending(year, compound(100, 3, n), 1000, compound(100, 5, n), compound(100, 2, n)));
        }
        int n = SLOWDOWN_YEAR - 1 - first;
        AgregatedRecord r = rec("PL", SLOWDOWN_YEAR, consumption, 1, unemployment, bd(100));
        records.add(r);
        spending.add(spending(SLOWDOWN_YEAR,
                compound(100, 3, n).multiply(bd(1 + cultureGrowth / 100)), 1000,
                compound(100, 5, n).multiply(bd(1 + carsGrowth / 100)),
                compound(100, 2, n).multiply(bd(1 + careGrowth / 100))));
        new LipstickAnalyzer().analyze(records, spending, Map.of());
        return r;
    }

    private static LipstickEffect effect(Double consumption, double cultureGrowth) {
        return analyze(2000, consumption, 5, cultureGrowth, 0, 0).getLipstickEffect();
    }

    private static void assertNumber(double expected, BigDecimal actual) {
        assertEquals(expected, actual.doubleValue(), 0.01);
    }

    @Test
    void comparesCultureWithAllConsumption() {
        assertEquals(TAK, effect(-1.0, 5));
        assertEquals(TAK, effect(-4.0, 1), "wolniej niz zwykle, ale duzo lepiej niz konsumpcja");
        assertEquals(CZESCIOWY, effect(-4.0, -1), "kultura spadla, ale mniej niz konsumpcja");
        assertEquals(NIE, effect(-1.0, 0.0), "ta sama przewaga co zwykle to za malo");
        assertEquals(NIE, effect(-1.0, -3));
        assertEquals(BRAK_SPOWOLNIENIA, effect(1.0, 5));
        assertEquals(BRAK_DANYCH, effect(null, 5));
    }

    @Test
    void needsEnoughNormalYears() {
        assertEquals(BRAK_DANYCH, analyze(2004, -1.0, 5, 5, 0, 0).getLipstickEffect());
    }

    @Test
    void computesDeviationsForCategories() {
        AgregatedRecord r = analyze(2000, -1.0, 5, 4, -10, 3);
        assertNumber(3, r.getUsualGrowthPct());
        assertNumber(1, r.getExcessGrowthPp());
        assertNumber(-15, r.getCategoryExcess().get(SpendingCategory.CARS));
        assertNumber(1, r.getCategoryExcess().get(SpendingCategory.PERSONAL_CARE));
        assertNumber(1, r.getSmallPleasuresExcessPp());
        assertNumber(-15, r.getBigPurchasesExcessPp());
        assertNull(r.getCategoryExcess().get(SpendingCategory.HOLIDAYS));
    }

    @Test
    void fallingConsumptionIsSlowdown() {
        assertEquals(true, analyze(2000, -0.5, 5, 3, 0, 0).getEconomicSlowdown());
    }

    @Test
    void risingUnemploymentAloneIsNotSlowdown() {
        assertEquals(false, analyze(2000, 2.0, 5.5, 3, 0, 0).getEconomicSlowdown());
    }

    @Test
    void fallingGdpNeedsRisingUnemploymentToBeSlowdown() {
        AgregatedRecord both = rec("PL", 2009, 1.0, -1, 5.5, bd(100));
        AgregatedRecord gdpOnly = rec("PL", 2010, 1.0, -1, 5.5, bd(100));
        new LipstickAnalyzer().analyze(List.of(rec("PL", 2008, 1.0, 1, 5, bd(100)), both), List.of(), Map.of());
        new LipstickAnalyzer().analyze(List.of(rec("PL", 2009, 1.0, 1, 5.4, bd(100)), gdpOnly), List.of(), Map.of());
        assertEquals(true, both.getEconomicSlowdown());
        assertEquals(false, gdpOnly.getEconomicSlowdown());
    }

    @Test
    void warOnTerritoryIsNotAssessedAndCrisisIsOnlyTagged() {
        AgregatedRecord war = rec("HR", 1995, -1.0, -1, 5, bd(100));
        AgregatedRecord crisis = rec("PL", 2009, -1.0, -1, 5, bd(100));
        new LipstickAnalyzer().analyze(List.of(war, crisis), List.of(), Map.of());
        assertEquals(WOJNA, war.getLipstickEffect());
        assertEquals(EventType.KRYZYS_FINANSOWY, crisis.getEventType());
        assertEquals(BRAK_DANYCH, crisis.getLipstickEffect());
    }

    @Test
    void eventCatalogCoversOnlyListedCountries() {
        var events = EventCatalog.load();
        assertTrue(events.stream().anyMatch(e -> e.applies("US", 2009)));
        assertFalse(events.stream().anyMatch(e -> e.applies("US", 2012)));
    }

    @Test
    void pandemicYearsAreNotAssessed() {
        AgregatedRecord r = rec("PL", 2020, -1.0, -1, 5, bd(100));
        new LipstickAnalyzer().analyze(List.of(r), List.of(), Map.of());
        assertEquals(PANDEMIA, r.getLipstickEffect());
    }

    @Test
    void ignoresImputedUnemployment() {
        AgregatedRecord r = rec("PL", 2009, 1.0, -1, 9, bd(100));
        r.setImputedFields(Set.of("unemployment"));
        new LipstickAnalyzer().analyze(List.of(rec("PL", 2008, 1.0, 1, 5, bd(100)), r), List.of(), Map.of());
        assertNull(r.getUnemploymentChange());
        assertNull(r.getEconomicSlowdown());
    }

    @Test
    void nationalCurrencySpendingGivesGrowthAndShareButNoEuroLevels() {
        List<AgregatedRecord> records = new ArrayList<>();
        List<HouseholdSpending> spending = new ArrayList<>();
        for (int year = 2007; year <= 2008; year++) {
            records.add(rec("GB", year, 2.0, 1, 5, bd(100)));
            BigDecimal real = year == 2007 ? bd(100) : bd(103);
            spending.add(new HouseholdSpending("GB", year, real, real, bd(1000), Map.of(), "GBP", HouseholdSpending.OECD));
        }
        new LipstickAnalyzer().analyze(records, spending, Map.of());
        AgregatedRecord r = records.get(1);
        assertNull(r.getCultureRealPerCapitaEUR());
        assertNull(r.getCulturePerCapitaEUR());
        assertNumber(3, r.getCultureRealGrowthPct());
        assertNumber(10.3, r.getCultureSharePct());
        assertEquals("REKREACJA_OECD", r.getLipstickBasis());
    }

    private static List<AgregatedRecord> world(String country, double lastGrowth) {
        List<AgregatedRecord> records = new ArrayList<>();
        for (int year = 2000; year < SLOWDOWN_YEAR; year++) {
            records.add(rec(country, year, 2.0, 1, 5, compound(100e6, 4, year - 2000)));
        }
        records.add(rec(country, SLOWDOWN_YEAR, -3.0, -1, 5,
                compound(100e6, 4, 8).multiply(bd(1 + lastGrowth / 100))));
        return records;
    }

    private static Map<Integer, BigDecimal> flatCpi() {
        Map<Integer, BigDecimal> cpi = new java.util.HashMap<>();
        for (int year = 2000; year <= SLOWDOWN_YEAR; year++) cpi.put(year, bd(100));
        return cpi;
    }

    @Test
    void worldUsesRealBoxOffice() {
        List<AgregatedRecord> records = world("WLD", 10);
        new LipstickAnalyzer().analyze(records, List.of(), flatCpi());
        AgregatedRecord r = records.get(records.size() - 1);
        assertNumber(4, r.getUsualGrowthPct());
        assertNumber(10, r.getAssessedGrowthPct());
        assertEquals(TAK, r.getLipstickEffect());
    }

    @Test
    void countryWithoutSpendingDataIsNotJudgedByGlobalBoxOffice() {
        List<AgregatedRecord> records = world("US", 10);
        new LipstickAnalyzer().analyze(records, List.of(), flatCpi());
        assertEquals(BRAK_DANYCH, records.get(records.size() - 1).getLipstickEffect());
    }
}
