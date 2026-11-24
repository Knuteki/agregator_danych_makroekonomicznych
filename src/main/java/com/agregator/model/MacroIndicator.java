package com.agregator.model;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * Reprezentuje wskazniki makroekonomiczne dla danego kraju i roku.
 * Dane pobierane z World Bank API.
 *
 * Wskazniki World Bank:
 *   FP.CPI.TOTL.ZG  – inflacja CPI (%)
 *   SL.UEM.TOTL.ZS  – stopa bezrobocia (% sily roboczej)
 *   NY.GDP.MKTP.KD.ZG – realny wzrost PKB (%)
 */
public class MacroIndicator {

    private Integer year;
    private String countryCode;
    private BigDecimal inflationRate;      // CPI inflation, % rocznie
    private BigDecimal unemploymentRate;   // % sily roboczej
    private BigDecimal gdpGrowthRate;      // realny wzrost PKB, %
    private BigDecimal gdpPerCapitaGrowth; // realny wzrost PKB na osobe, %
    private BigDecimal consumptionPerCapitaGrowth; // realny wzrost konsumpcji prywatnej na osobe, %
    private BigDecimal population; // liczba ludnosci
    private final Set<String> imputedFields = new TreeSet<>(); // pola uzupelnione srednia

    // ----------------------------------------------------------------
    // Konstruktory
    // ----------------------------------------------------------------

    public MacroIndicator() {}

    public MacroIndicator(Integer year, String countryCode,
                          BigDecimal inflationRate,
                          BigDecimal unemploymentRate,
                          BigDecimal gdpGrowthRate) {
        this.year = year;
        this.countryCode = countryCode;
        this.inflationRate = inflationRate;
        this.unemploymentRate = unemploymentRate;
        this.gdpGrowthRate = gdpGrowthRate;
    }

    // ----------------------------------------------------------------
    // Gettery i Settery
    // ----------------------------------------------------------------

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

    public BigDecimal getGdpPerCapitaGrowth() { return gdpPerCapitaGrowth; }
    public void setGdpPerCapitaGrowth(BigDecimal gdpPerCapitaGrowth) { this.gdpPerCapitaGrowth = gdpPerCapitaGrowth; }

    public BigDecimal getConsumptionPerCapitaGrowth() { return consumptionPerCapitaGrowth; }
    public void setConsumptionPerCapitaGrowth(BigDecimal consumptionPerCapitaGrowth) { this.consumptionPerCapitaGrowth = consumptionPerCapitaGrowth; }

    public BigDecimal getPopulation() { return population; }
    public void setPopulation(BigDecimal population) { this.population = population; }

    public Set<String> getImputedFields() { return imputedFields; }

    // ----------------------------------------------------------------
    // equals / hashCode – klucz: rok + kraj
    // ----------------------------------------------------------------

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        MacroIndicator that = (MacroIndicator) o;
        return Objects.equals(year, that.year)
            && Objects.equals(countryCode, that.countryCode);
    }

    @Override
    public int hashCode() {
        return Objects.hash(year, countryCode);
    }

    @Override
    public String toString() {
        return "MacroIndicator{" +
               "year=" + year +
               ", country='" + countryCode + '\'' +
               ", inflation=" + inflationRate +
               ", unemployment=" + unemploymentRate +
               ", gdpGrowth=" + gdpGrowthRate + '}';
    }
}
