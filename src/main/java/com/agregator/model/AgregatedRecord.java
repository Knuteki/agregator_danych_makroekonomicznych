package com.agregator.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public class AgregatedRecord {
    private Long id;
    private Integer year;
    private String countryCode;

    private BigDecimal inflationRate;
    private BigDecimal unemploymentRate;
    private BigDecimal gdpGrowthRate;

    private BigDecimal totalBoxOfficeUSD;
    private Integer moviesCount;
    private String topMovieTitle;
    private BigDecimal topMovieRevenueUSD;

    private BigDecimal gdpPerCapitaGrowth;
    private BigDecimal consumptionPerCapitaGrowth;
    private BigDecimal population;
    private BigDecimal unemploymentChange;
    private BigDecimal culturePerCapitaEUR;
    private BigDecimal cultureRealPerCapitaEUR;
    private BigDecimal cultureRealLevel;
    private BigDecimal worldCoveragePct;
    private BigDecimal cultureRealGrowthPct;
    private BigDecimal cultureSharePct;
    private BigDecimal cultureShareChange;
    private BigDecimal boxOfficeRealUSD;
    private BigDecimal boxOfficeRealGrowthPct;
    private Boolean pandemicYear;
    private Boolean economicSlowdown;
    private String lipstickBasis;
    private LipstickEffect lipstickEffect;
    private BigDecimal assessedGrowthPct;
    private BigDecimal usualGrowthPct;
    private BigDecimal excessGrowthPp;
    private BigDecimal relativeExcessPp;
    private BigDecimal smallPleasuresExcessPp;
    private BigDecimal bigPurchasesExcessPp;
    private final Map<SpendingCategory, BigDecimal> categoryRealPerCapita = new EnumMap<>(SpendingCategory.class);
    private final Map<SpendingCategory, BigDecimal> categoryGrowth = new EnumMap<>(SpendingCategory.class);
    private final Map<SpendingCategory, BigDecimal> categoryExcess = new EnumMap<>(SpendingCategory.class);

    private EventType eventType;
    private String eventName;

    private Set<String> imputedFields = Set.of();

    private LocalDateTime createdAt;

    public AgregatedRecord() {
        this.createdAt = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
    }

    public AgregatedRecord(Integer year, String countryCode,
                           BigDecimal inflationRate, BigDecimal unemploymentRate,
                           BigDecimal gdpGrowthRate,
                           BigDecimal totalBoxOfficeUSD, Integer moviesCount,
                           String topMovieTitle) {
        this();
        this.year = year;
        this.countryCode = countryCode;
        this.inflationRate = inflationRate;
        this.unemploymentRate = unemploymentRate;
        this.gdpGrowthRate = gdpGrowthRate;
        this.totalBoxOfficeUSD = totalBoxOfficeUSD;
        this.moviesCount = moviesCount;
        this.topMovieTitle = topMovieTitle;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Integer getYear() { return year; }
    public void setYear(Integer year) { this.year = year; }

    public String getCountryCode() { return countryCode; }
    public void setCountryCode(String countryCode) { this.countryCode = countryCode; }

    public BigDecimal getInflationRate() { return inflationRate; }
    public void setInflationRate(BigDecimal inflationRate) { this.inflationRate = inflationRate; }

    public BigDecimal getUnemploymentRate() { return unemploymentRate; }
    public void setUnemploymentRate(BigDecimal unemploymentRate) { this.unemploymentRate = unemploymentRate; }

    public BigDecimal getGdpGrowthRate() { return gdpGrowthRate; }
    public void setGdpGrowthRate(BigDecimal gdpGrowthRate) { this.gdpGrowthRate = gdpGrowthRate; }

    public BigDecimal getTotalBoxOfficeUSD() { return totalBoxOfficeUSD; }
    public void setTotalBoxOfficeUSD(BigDecimal totalBoxOfficeUSD) { this.totalBoxOfficeUSD = totalBoxOfficeUSD; }

    public Integer getMoviesCount() { return moviesCount; }
    public void setMoviesCount(Integer moviesCount) { this.moviesCount = moviesCount; }

    public String getTopMovieTitle() { return topMovieTitle; }
    public void setTopMovieTitle(String topMovieTitle) { this.topMovieTitle = topMovieTitle; }

    public BigDecimal getTopMovieRevenueUSD() { return topMovieRevenueUSD; }
    public void setTopMovieRevenueUSD(BigDecimal topMovieRevenueUSD) { this.topMovieRevenueUSD = topMovieRevenueUSD; }

    public BigDecimal getGdpPerCapitaGrowth() { return gdpPerCapitaGrowth; }
    public void setGdpPerCapitaGrowth(BigDecimal gdpPerCapitaGrowth) { this.gdpPerCapitaGrowth = gdpPerCapitaGrowth; }

    public BigDecimal getConsumptionPerCapitaGrowth() { return consumptionPerCapitaGrowth; }
    public void setConsumptionPerCapitaGrowth(BigDecimal consumptionPerCapitaGrowth) { this.consumptionPerCapitaGrowth = consumptionPerCapitaGrowth; }

    public BigDecimal getPopulation() { return population; }
    public void setPopulation(BigDecimal population) { this.population = population; }

    public BigDecimal getUnemploymentChange() { return unemploymentChange; }
    public void setUnemploymentChange(BigDecimal unemploymentChange) { this.unemploymentChange = unemploymentChange; }

    public BigDecimal getCulturePerCapitaEUR() { return culturePerCapitaEUR; }
    public void setCulturePerCapitaEUR(BigDecimal culturePerCapitaEUR) { this.culturePerCapitaEUR = culturePerCapitaEUR; }

    public BigDecimal getWorldCoveragePct() { return worldCoveragePct; }
    public void setWorldCoveragePct(BigDecimal worldCoveragePct) { this.worldCoveragePct = worldCoveragePct; }

    public BigDecimal getCultureRealLevel() { return cultureRealLevel; }
    public void setCultureRealLevel(BigDecimal cultureRealLevel) { this.cultureRealLevel = cultureRealLevel; }

    public BigDecimal getCultureRealPerCapitaEUR() { return cultureRealPerCapitaEUR; }
    public void setCultureRealPerCapitaEUR(BigDecimal cultureRealPerCapitaEUR) { this.cultureRealPerCapitaEUR = cultureRealPerCapitaEUR; }

    public BigDecimal getCultureRealGrowthPct() { return cultureRealGrowthPct; }
    public void setCultureRealGrowthPct(BigDecimal cultureRealGrowthPct) { this.cultureRealGrowthPct = cultureRealGrowthPct; }

    public BigDecimal getCultureSharePct() { return cultureSharePct; }
    public void setCultureSharePct(BigDecimal cultureSharePct) { this.cultureSharePct = cultureSharePct; }

    public BigDecimal getCultureShareChange() { return cultureShareChange; }
    public void setCultureShareChange(BigDecimal cultureShareChange) { this.cultureShareChange = cultureShareChange; }

    public BigDecimal getBoxOfficeRealUSD() { return boxOfficeRealUSD; }
    public void setBoxOfficeRealUSD(BigDecimal boxOfficeRealUSD) { this.boxOfficeRealUSD = boxOfficeRealUSD; }

    public BigDecimal getBoxOfficeRealGrowthPct() { return boxOfficeRealGrowthPct; }
    public void setBoxOfficeRealGrowthPct(BigDecimal boxOfficeRealGrowthPct) { this.boxOfficeRealGrowthPct = boxOfficeRealGrowthPct; }

    public Boolean getPandemicYear() { return pandemicYear; }
    public void setPandemicYear(Boolean pandemicYear) { this.pandemicYear = pandemicYear; }

    public Boolean getEconomicSlowdown() { return economicSlowdown; }
    public void setEconomicSlowdown(Boolean economicSlowdown) { this.economicSlowdown = economicSlowdown; }

    public String getLipstickBasis() { return lipstickBasis; }
    public void setLipstickBasis(String lipstickBasis) { this.lipstickBasis = lipstickBasis; }

    public LipstickEffect getLipstickEffect() { return lipstickEffect; }
    public void setLipstickEffect(LipstickEffect lipstickEffect) { this.lipstickEffect = lipstickEffect; }

    public Set<String> getImputedFields() { return imputedFields; }
    public void setImputedFields(Set<String> imputedFields) { this.imputedFields = imputedFields; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    public BigDecimal getAssessedGrowthPct() { return assessedGrowthPct; }
    public void setAssessedGrowthPct(BigDecimal assessedGrowthPct) { this.assessedGrowthPct = assessedGrowthPct; }

    public BigDecimal getUsualGrowthPct() { return usualGrowthPct; }
    public void setUsualGrowthPct(BigDecimal usualGrowthPct) { this.usualGrowthPct = usualGrowthPct; }

    public BigDecimal getExcessGrowthPp() { return excessGrowthPp; }
    public void setExcessGrowthPp(BigDecimal excessGrowthPp) { this.excessGrowthPp = excessGrowthPp; }

    public BigDecimal getRelativeExcessPp() { return relativeExcessPp; }
    public void setRelativeExcessPp(BigDecimal relativeExcessPp) { this.relativeExcessPp = relativeExcessPp; }

    public BigDecimal getSmallPleasuresExcessPp() { return smallPleasuresExcessPp; }
    public void setSmallPleasuresExcessPp(BigDecimal smallPleasuresExcessPp) { this.smallPleasuresExcessPp = smallPleasuresExcessPp; }

    public BigDecimal getBigPurchasesExcessPp() { return bigPurchasesExcessPp; }
    public void setBigPurchasesExcessPp(BigDecimal bigPurchasesExcessPp) { this.bigPurchasesExcessPp = bigPurchasesExcessPp; }

    public EventType getEventType() { return eventType; }
    public void setEventType(EventType eventType) { this.eventType = eventType; }

    public String getEventName() { return eventName; }
    public void setEventName(String eventName) { this.eventName = eventName; }

    public Map<SpendingCategory, BigDecimal> getCategoryRealPerCapita() { return categoryRealPerCapita; }

    public Map<SpendingCategory, BigDecimal> getCategoryGrowth() { return categoryGrowth; }

    public Map<SpendingCategory, BigDecimal> getCategoryExcess() { return categoryExcess; }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        AgregatedRecord that = (AgregatedRecord) o;
        return Objects.equals(year, that.year)
            && Objects.equals(countryCode, that.countryCode);
    }

    @Override
    public int hashCode() {
        return Objects.hash(year, countryCode);
    }

    @Override
    public String toString() {
        return "AgregatedRecord{" +
               "year=" + year +
               ", countryCode='" + countryCode + '\'' +
               ", inflationRate=" + inflationRate +
               ", unemploymentRate=" + unemploymentRate +
               ", gdpGrowthRate=" + gdpGrowthRate +
               ", totalBoxOffice=" + totalBoxOfficeUSD + "USD" +
               ", moviesCount=" + moviesCount +
               ", topMovie='" + topMovieTitle + '\'' +
               ", topMovieRevenue=" + topMovieRevenueUSD + "USD}";
    }
}
