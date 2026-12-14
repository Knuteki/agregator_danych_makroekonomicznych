package com.agregator.model;

import java.math.BigDecimal;
import java.util.Map;

/**
 * Wydatki gospodarstw domowych jednego kraju w jednym roku (Eurostat, mln EUR).
 *
 * @param nominal      uslugi kulturalne (COICOP 2018: CP096), ceny biezace
 * @param real         uslugi kulturalne, ceny stale 2020
 * @param totalNominal cala konsumpcja gospodarstw, ceny biezace
 * @param otherReal    pozostale kategorie, ceny stale 2020
 */
public record HouseholdSpending(String countryCode, int year,
                                BigDecimal nominal, BigDecimal real, BigDecimal totalNominal,
                                Map<SpendingCategory, BigDecimal> otherReal) {

    public HouseholdSpending(String countryCode, int year,
                             BigDecimal nominal, BigDecimal real, BigDecimal totalNominal) {
        this(countryCode, year, nominal, real, totalNominal, Map.of());
    }
}
