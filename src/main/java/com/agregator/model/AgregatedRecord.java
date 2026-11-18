package com.agregator.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Zunifikowany rekord danych – wynik polaczenia (Merge) wskaznikow makro
 * i danych box-office dla danego roku i kraju.
 *
 * Jest to glowna encja zapisywana do tabeli Oracle SQL
 * EFEKT_SZMINKI_ANALIZA oraz do pliku CSV.
 *
 * Etap 1 – Inicjalizacja modelu danych.
 */
public class AgregatedRecord {

    private Long id;
    private Integer year;
    private String countryCode;

    // --- Wskazniki makroekonomiczne (zrodlo: World Bank API) ---
    private BigDecimal inflationRate;      // CPI inflation %
    private BigDecimal unemploymentRate;   // % sily roboczej
    private BigDecimal gdpGrowthRate;      // realny wzrost PKB %

    // --- Dane box-office (zrodlo: TMDB API) ---
    private BigDecimal totalBoxOfficeUSD;  // suma przychodow top-N filmow w USD
    private Integer moviesCount;           // liczba filmow uwzglednionych
    private String topMovieTitle;          // tytul filmu z najwyzszym przychodem

    private LocalDateTime createdAt;       // timestamp wygenerowania rekordu

    // ----------------------------------------------------------------
    // Konstruktory
    // ----------------------------------------------------------------

    public AgregatedRecord() {
        this.createdAt = LocalDateTime.now();
        this.countryCode = "PL";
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

    // ----------------------------------------------------------------
    // Gettery i Settery
    // ----------------------------------------------------------------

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

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    // ----------------------------------------------------------------
    // equals / hashCode – klucz: rok + kraj (jeden rekord per rok per kraj)
    // ----------------------------------------------------------------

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
               ", topMovie='" + topMovieTitle + '\'' + '}';
    }
}
