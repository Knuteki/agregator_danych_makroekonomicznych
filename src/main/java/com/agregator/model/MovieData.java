package com.agregator.model;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * Reprezentuje dane o filmie pobrane z TMDB API (The Movie Database).
 * Zawiera roczne przychody box-office w USD oraz metadane produkcji.
 *
 * Endpoint TMDB: GET /discover/movie?sort_by=revenue.desc&primary_release_year=YYYY
 */
public class MovieData {

    private Integer year;
    private String title;
    private BigDecimal revenueUSD;      // przychod globalny w USD
    private Integer tmdbId;             // unikalny identyfikator w TMDB
    private Double popularity;          // wskaznik popularnosci TMDB
    private String originalLanguage;    // jezyk oryginalny (np. "en")

    // ----------------------------------------------------------------
    // Konstruktory
    // ----------------------------------------------------------------

    public MovieData() {}

    public MovieData(Integer year, String title, BigDecimal revenueUSD,
                     Integer tmdbId, Double popularity, String originalLanguage) {
        this.year = year;
        this.title = title;
        this.revenueUSD = revenueUSD;
        this.tmdbId = tmdbId;
        this.popularity = popularity;
        this.originalLanguage = originalLanguage;
    }

    // ----------------------------------------------------------------
    // Gettery i Settery
    // ----------------------------------------------------------------

    public Integer getYear() { return year; }
    public void setYear(Integer year) { this.year = year; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public BigDecimal getRevenueUSD() { return revenueUSD; }
    public void setRevenueUSD(BigDecimal revenueUSD) { this.revenueUSD = revenueUSD; }

    public Integer getTmdbId() { return tmdbId; }
    public void setTmdbId(Integer tmdbId) { this.tmdbId = tmdbId; }

    public Double getPopularity() { return popularity; }
    public void setPopularity(Double popularity) { this.popularity = popularity; }

    public String getOriginalLanguage() { return originalLanguage; }
    public void setOriginalLanguage(String originalLanguage) { this.originalLanguage = originalLanguage; }

    // ----------------------------------------------------------------
    // equals / hashCode – klucz: tmdbId (unikalny identyfikator)
    // ----------------------------------------------------------------

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        MovieData that = (MovieData) o;
        return Objects.equals(tmdbId, that.tmdbId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(tmdbId);
    }

    @Override
    public String toString() {
        return "MovieData{" +
               "year=" + year +
               ", title='" + title + '\'' +
               ", revenue=" + revenueUSD + "USD" +
               ", tmdbId=" + tmdbId + '}';
    }
}
