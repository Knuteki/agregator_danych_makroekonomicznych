package com.agregator.analysis;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

import java.util.List;

/**
 * Ustrukturyzowany wynik analizy AI. Schemat JSON tej klasy jest wysylany
 * do Claude (structured outputs), wiec odpowiedz zawsze ma ten ksztalt.
 */
public record AiReport(
        @JsonPropertyDescription("Jedno zdanie po polsku: czy dane potwierdzaja efekt szminki.")
        String headline,

        @JsonPropertyDescription("Ogolny werdykt: POTWIERDZONY, CZESCIOWO_POTWIERDZONY, NIEPOTWIERDZONY albo NIEROZSTRZYGNIETY.")
        String verdict,

        @JsonPropertyDescription("Poziom pewnosci werdyktu: NISKI, SREDNI albo WYSOKI.")
        String confidence,

        @JsonPropertyDescription("Podsumowanie analizy po polsku, 2-4 akapity oddzielone pusta linia. Prosty jezyk, konkretne liczby z danych.")
        String summary,

        @JsonPropertyDescription("Wnioski dla kazdego kraju z danych (rowniez WLD).")
        List<CountryInsight> countries,

        @JsonPropertyDescription("3-8 najciekawszych par kraj-rok z wyjasnieniem.")
        List<KeyYear> keyYears,

        @JsonPropertyDescription("Ograniczenia danych i metody, ktore czytelnik powinien znac.")
        List<String> caveats,

        @JsonPropertyDescription("Propozycje dalszej analizy lub dodatkowych danych.")
        List<String> recommendations) {

    public record CountryInsight(
            @JsonPropertyDescription("Kod kraju dokladnie jak w danych, np. PL albo WLD.")
            String countryCode,
            @JsonPropertyDescription("Werdykt dla kraju: POTWIERDZONY, CZESCIOWO_POTWIERDZONY, NIEPOTWIERDZONY albo NIEROZSTRZYGNIETY.")
            String verdict,
            @JsonPropertyDescription("2-4 zdania po polsku z liczbami z danych.")
            String insight) {
    }

    public record KeyYear(
            @JsonPropertyDescription("Rok, np. 2009.")
            int year,
            @JsonPropertyDescription("Kod kraju dokladnie jak w danych.")
            String countryCode,
            @JsonPropertyDescription("Krotki tytul, np. 'Kryzys finansowy'.")
            String title,
            @JsonPropertyDescription("1-3 zdania wyjasnienia po polsku.")
            String explanation) {
    }
}
