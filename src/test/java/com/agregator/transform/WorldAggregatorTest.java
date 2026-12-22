package com.agregator.transform;

import com.agregator.model.AgregatedRecord;
import com.agregator.model.EconomicEvent;
import com.agregator.model.EventType;
import com.agregator.model.SpendingCategory;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.agregator.model.LipstickEffect.*;
import static org.junit.jupiter.api.Assertions.*;

class WorldAggregatorTest {
    private static final List<String> COUNTRIES = List.of("AA", "BB", "CC", "DD", "EE", "FF");

    private static BigDecimal bd(double v) { return BigDecimal.valueOf(v); }

    private static AgregatedRecord member(String country, int year, double consumption, double culture,
                                          double gdp, Double unemploymentChange) {
        AgregatedRecord r = new AgregatedRecord(year, country, null, null, null, null, null, null);
        r.setConsumptionPerCapitaGrowth(bd(consumption));
        r.setGdpPerCapitaGrowth(bd(gdp));
        r.setCultureRealGrowthPct(bd(culture));
        r.setUnemploymentChange(unemploymentChange == null ? null : bd(unemploymentChange));
        r.setPopulation(bd(1000));
        return r;
    }

    private static Map<String, BigDecimal> equalWeights(int from, int to, double world) {
        Map<String, BigDecimal> w = new HashMap<>();
        for (int year = from; year <= to; year++) {
            COUNTRIES.forEach(c -> w.put(c + "|" + 0, bd(0)));
            for (String c : COUNTRIES) w.put(c + "|" + year, bd(100));
            w.put("WLD|" + year, bd(world));
        }
        return w;
    }

    private static List<AgregatedRecord> aggregate(List<AgregatedRecord> records, Map<String, BigDecimal> weights) {
        LipstickAnalyzer analyzer = new LipstickAnalyzer(List.of());
        return new WorldAggregator(analyzer).aggregate(records, weights);
    }

    @Test
    void weighsGrowthByPreviousYearConsumption() {
        List<AgregatedRecord> records = new ArrayList<>();
        double[] culture = {10, 0, 0, 0, 0, 0};
        for (int i = 0; i < COUNTRIES.size(); i++) {
            records.add(member(COUNTRIES.get(i), 2005, 2, culture[i], 1, 0.0));
        }
        Map<String, BigDecimal> weights = new HashMap<>();
        for (int i = 0; i < COUNTRIES.size(); i++) weights.put(COUNTRIES.get(i) + "|2004", bd(i == 0 ? 500 : 100));
        weights.put("WLD|2004", bd(2000));
        AgregatedRecord world = aggregate(records, weights).get(0);
        assertEquals(WorldAggregator.CODE, world.getCountryCode());
        assertEquals(0, bd(5).compareTo(world.getCultureRealGrowthPct()), "500 z 1000 wagi razy 10");
        assertEquals(0, bd(50).compareTo(world.getWorldCoveragePct()), "1000 z 2000");
        assertEquals(bd(6000), world.getPopulation());
        assertEquals("SUMA_KRAJOW", world.getLipstickBasis());
    }

    @Test
    void needsEnoughCountriesAndSkipsWarTerritory() {
        List<AgregatedRecord> records = new ArrayList<>();
        for (String c : COUNTRIES.subList(0, 4)) records.add(member(c, 2005, 2, 3, 1, 0.0));
        assertTrue(aggregate(records, equalWeights(2004, 2005, 1000)).isEmpty());

        List<AgregatedRecord> six = new ArrayList<>();
        for (String c : COUNTRIES) six.add(member(c, 2005, 2, 3, 1, 0.0));
        six.get(0).setEventType(EventType.WOJNA_W_KRAJU);
        List<AgregatedRecord> five = aggregate(six, equalWeights(2004, 2005, 1000));
        assertEquals(1, five.size());
        assertEquals(0, bd(50).compareTo(five.get(0).getWorldCoveragePct()), "kraj w wojnie nie liczy sie do pokrycia");
        six.get(1).setEventType(EventType.WOJNA_W_KRAJU);
        assertTrue(aggregate(six, equalWeights(2004, 2005, 1000)).isEmpty());
    }

    @Test
    void skipsYearsCoveringTooLittleOfTheWorld() {
        List<AgregatedRecord> records = new ArrayList<>();
        for (String c : COUNTRIES) records.add(member(c, 2005, 2, 3, 1, 0.0));
        assertEquals(1, aggregate(records, equalWeights(2004, 2005, 1000)).size(), "600 z 1000");
        assertTrue(aggregate(records, equalWeights(2004, 2005, 5000)).isEmpty(), "600 z 5000 to 12%");
    }

    @Test
    void ignoresWorldRowAndYearsWithoutWeights() {
        List<AgregatedRecord> records = new ArrayList<>();
        for (String c : COUNTRIES) records.add(member(c, 2005, 2, 3, 1, 0.0));
        records.add(member("WLD", 2005, 2, 99, 1, 0.0));
        Map<String, BigDecimal> weights = equalWeights(2004, 2005, 1000);
        List<AgregatedRecord> result = aggregate(records, weights);
        assertEquals(1, result.size());
        assertEquals(0, bd(3).compareTo(result.get(0).getCultureRealGrowthPct()));
        weights.keySet().removeIf(k -> k.endsWith("|2004"));
        assertTrue(aggregate(records, weights).isEmpty());
    }

    @Test
    void assessesTheCompositeLikeACountry() {
        List<AgregatedRecord> records = new ArrayList<>();
        for (int year = 2001; year <= 2007; year++) {
            for (String c : COUNTRIES) records.add(member(c, year, 2, 3, 1, 0.0));
        }
        for (String c : COUNTRIES) records.add(member(c, 2008, -2, 1, -1, 1.0));
        for (String c : COUNTRIES) records.add(member(c, 2009, -2, -4, -1, 1.0));
        List<AgregatedRecord> result = aggregate(records, equalWeights(2000, 2009, 1000));

        AgregatedRecord normal = result.get(0);
        assertEquals(BRAK_SPOWOLNIENIA, normal.getLipstickEffect());
        AgregatedRecord y2008 = result.stream().filter(r -> r.getYear() == 2008).findFirst().orElseThrow();
        assertEquals(true, y2008.getEconomicSlowdown());
        assertEquals(TAK, y2008.getLipstickEffect(), "kultura rosnie mimo spadku konsumpcji");
        AgregatedRecord y2009 = result.stream().filter(r -> r.getYear() == 2009).findFirst().orElseThrow();
        assertEquals(NIE, y2009.getLipstickEffect());
        assertNull(y2008.getCategoryGrowth().get(SpendingCategory.CARS));
    }
}
