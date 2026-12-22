package com.agregator.transform;

import com.agregator.model.AgregatedRecord;
import com.agregator.model.EventType;
import com.agregator.model.SpendingCategory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

public class WorldAggregator {
    private static final Logger log = LoggerFactory.getLogger(WorldAggregator.class);

    public static final String CODE = "SWIAT";
    static final String WORLD = "WLD";
    static final int MIN_COUNTRIES = 5;
    static final BigDecimal MIN_COVERAGE_PCT = BigDecimal.valueOf(30);
    private static final Set<String> AGGREGATES = Set.of(WORLD, CODE);
    private static final MathContext MC = MathContext.DECIMAL64;
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final LipstickAnalyzer analyzer;

    public WorldAggregator(LipstickAnalyzer analyzer) {
        this.analyzer = analyzer;
    }

    public List<AgregatedRecord> aggregate(List<AgregatedRecord> analyzed, Map<String, BigDecimal> weights) {
        Map<Integer, List<AgregatedRecord>> byYear = analyzed.stream()
                .filter(r -> !AGGREGATES.contains(r.getCountryCode()))
                .collect(Collectors.groupingBy(AgregatedRecord::getYear, TreeMap::new, Collectors.toList()));

        List<AgregatedRecord> result = new ArrayList<>();
        byYear.forEach((year, rows) -> {
            AgregatedRecord record = build(year, rows, weights);
            if (record != null) result.add(record);
        });
        if (result.isEmpty()) {
            log.warn("[Swiat] Za malo krajow z wagami i danymi o wydatkach, agregat pominiety");
            return result;
        }
        analyzer.assessAggregate(result);
        log.info("[Swiat] Zbudowano {} lat agregatu (co najmniej {} krajow w roku)", result.size(), MIN_COUNTRIES);
        return result;
    }

    private record Member(AgregatedRecord record, BigDecimal weight) {}

    private AgregatedRecord build(int year, List<AgregatedRecord> rows, Map<String, BigDecimal> weights) {
        List<Member> members = new ArrayList<>();
        for (AgregatedRecord r : rows) {
            BigDecimal weight = weights.get(r.getCountryCode() + "|" + (year - 1));
            if (weight != null && weight.signum() > 0 && usable(r)) members.add(new Member(r, weight));
        }
        if (members.size() < MIN_COUNTRIES) return null;

        AgregatedRecord world = new AgregatedRecord(year, CODE, null, null, null, null, null, null);
        world.setConsumptionPerCapitaGrowth(average(members, AgregatedRecord::getConsumptionPerCapitaGrowth));
        world.setGdpPerCapitaGrowth(average(members, AgregatedRecord::getGdpPerCapitaGrowth));
        world.setCultureRealGrowthPct(average(members, AgregatedRecord::getCultureRealGrowthPct));
        world.setAssessedGrowthPct(world.getCultureRealGrowthPct());
        world.setUnemploymentChange(average(members, AgregatedRecord::getUnemploymentChange));
        for (SpendingCategory category : SpendingCategory.values()) {
            BigDecimal growth = average(members, r -> r.getCategoryGrowth().get(category));
            if (growth != null) world.getCategoryGrowth().put(category, growth);
        }
        world.setPopulation(members.stream().map(m -> m.record().getPopulation())
                .filter(p -> p != null).reduce(BigDecimal.ZERO, BigDecimal::add));
        world.setLipstickBasis("SUMA_KRAJOW");

        BigDecimal worldTotal = weights.get(WORLD + "|" + (year - 1));
        if (worldTotal != null && worldTotal.signum() > 0) {
            BigDecimal covered = members.stream().map(Member::weight).reduce(BigDecimal.ZERO, BigDecimal::add);
            world.setWorldCoveragePct(covered.multiply(HUNDRED).divide(worldTotal, 4, RoundingMode.HALF_UP));
            if (world.getWorldCoveragePct().compareTo(MIN_COVERAGE_PCT) < 0) return null;
        }
        return world;
    }

    private static boolean usable(AgregatedRecord r) {
        return r.getCultureRealGrowthPct() != null
                && r.getConsumptionPerCapitaGrowth() != null
                && r.getGdpPerCapitaGrowth() != null
                && r.getEventType() != EventType.WOJNA_W_KRAJU;
    }

    private static BigDecimal average(List<Member> members, Function<AgregatedRecord, BigDecimal> value) {
        BigDecimal sum = BigDecimal.ZERO, weightSum = BigDecimal.ZERO;
        int count = 0;
        for (Member m : members) {
            BigDecimal v = value.apply(m.record());
            if (v == null) continue;
            sum = sum.add(v.multiply(m.weight()));
            weightSum = weightSum.add(m.weight());
            count++;
        }
        if (count < MIN_COUNTRIES) return null;
        return sum.divide(weightSum, MC).setScale(4, RoundingMode.HALF_UP);
    }
}
