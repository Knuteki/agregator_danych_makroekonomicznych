package com.agregator.transform;

import com.agregator.model.AgregatedRecord;
import com.agregator.model.CultureSpending;
import com.agregator.model.LipstickEffect;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.agregator.model.LipstickEffect.*;
import static org.junit.jupiter.api.Assertions.*;

class LipstickAnalyzerTest {

    private static BigDecimal bd(double v) { return BigDecimal.valueOf(v); }

    private static AgregatedRecord rec(String country, int year, Double consumption, double gdp,
                                       double unemployment, double boxOffice) {
        AgregatedRecord r = new AgregatedRecord(year, country, null, bd(unemployment), null,
                bd(boxOffice), 10, "F");
        r.setConsumptionPerCapitaGrowth(consumption == null ? null : bd(consumption));
        r.setGdpPerCapitaGrowth(bd(gdp));
        r.setPopulation(bd(1_000_000));
        return r;
    }

    private static CultureSpending culture(int year, double nominal, double real, double total) {
        return new CultureSpending("PL", year, bd(nominal), bd(real), bd(total));
    }

    private static AgregatedRecord analyze(int year, Double consumption, double gdp, double unemployment,
                                           double nominal, double real, double total) {
        AgregatedRecord r = rec("PL", year, consumption, gdp, unemployment, 100);
        new LipstickAnalyzer().analyze(List.of(rec("PL", year - 1, 1.0, 1, 5, 100), r),
                List.of(culture(year - 1, 10, 10, 1000), culture(year, nominal, real, total)), Map.of());
        return r;
    }

    private static LipstickEffect effect(int year, Double consumption, double real, double nominal) {
        return analyze(year, consumption, 1, 5, nominal, real, 1000).getLipstickEffect();
    }

    @Test
    void classifiesCountryYears() {
        assertEquals(TAK, effect(2009, -1.0, 11, 11));
        assertEquals(CZESCIOWY, effect(2009, -1.0, 9, 11));
        assertEquals(NIE, effect(2009, -1.0, 9, 9));
        assertEquals(BRAK_SPOWOLNIENIA, effect(2009, 1.0, 11, 11));
        assertEquals(BRAK_DANYCH, effect(2009, null, 11, 11));
        assertEquals(PANDEMIA, effect(2020, -1.0, 11, 11));
    }

    @Test
    void computesPerCapitaShareAndChanges() {
        AgregatedRecord r = analyze(2009, 1.0, 1, 5.5, 12, 11, 1000);
        assertEquals(0, bd(12).compareTo(r.getCulturePerCapitaEUR()));
        assertEquals(0, bd(10).compareTo(r.getCultureRealGrowthPct()));
        assertEquals(0, bd(1.2).compareTo(r.getCultureSharePct()));
        assertEquals(0, bd(0.2).compareTo(r.getCultureShareChange()));
        assertEquals(true, r.getEconomicSlowdown(), "bezrobocie +0,5 pkt to spowolnienie");
    }

    @Test
    void ignoresImputedUnemployment() {
        AgregatedRecord r = rec("PL", 2009, 1.0, 1, 9, 100);
        r.setImputedFields(Set.of("unemployment"));
        new LipstickAnalyzer().analyze(List.of(rec("PL", 2008, 1.0, 1, 5, 100), r), List.of(), Map.of());
        assertNull(r.getUnemploymentChange());
        assertNull(r.getEconomicSlowdown());
    }

    @Test
    void worldUsesRealBoxOffice() {
        // nominalnie +10%, ale ceny +20% -> realnie spadek o 8,33%
        AgregatedRecord r = rec("WLD", 2009, -9.0, -1, 5, 110e6);
        new LipstickAnalyzer().analyze(List.of(rec("WLD", 2008, 1.0, 1, 5, 100e6), r), List.of(),
                Map.of(2008, bd(100), 2009, bd(120)));
        assertEquals(0, bd(-8.3333).compareTo(r.getBoxOfficeRealGrowthPct().setScale(4)));
        assertEquals(CZESCIOWY, r.getLipstickEffect(), "spadek mniejszy niz konsumpcji (-9%)");
    }

    @Test
    void countryWithoutCultureDataIsNotJudgedByGlobalBoxOffice() {
        AgregatedRecord r = rec("US", 2009, -2.0, -1, 5, 200);
        new LipstickAnalyzer().analyze(List.of(rec("US", 2008, 1.0, 1, 5, 100), r), List.of(),
                Map.of(2008, bd(100), 2009, bd(100)));
        assertEquals(BRAK_DANYCH, r.getLipstickEffect());
    }
}
