package com.agregator.model;

import java.math.BigDecimal;
import java.util.Map;

public record HouseholdSpending(String countryCode, int year,
                                BigDecimal nominal, BigDecimal real, BigDecimal totalNominal,
                                Map<SpendingCategory, BigDecimal> otherReal,
                                String currency, String source) {
    public static final String EUROSTAT = "EUROSTAT";
    public static final String OECD = "OECD";

    public HouseholdSpending(String countryCode, int year,
                             BigDecimal nominal, BigDecimal real, BigDecimal totalNominal,
                             Map<SpendingCategory, BigDecimal> otherReal) {
        this(countryCode, year, nominal, real, totalNominal, otherReal, "EUR", EUROSTAT);
    }

    public HouseholdSpending(String countryCode, int year,
                             BigDecimal nominal, BigDecimal real, BigDecimal totalNominal) {
        this(countryCode, year, nominal, real, totalNominal, Map.of());
    }

    public boolean inEuro() {
        return "EUR".equals(currency);
    }

    public boolean fromOecd() {
        return OECD.equals(source);
    }
}
