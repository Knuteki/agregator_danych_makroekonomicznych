package com.agregator.model;

import java.math.BigDecimal;
import java.util.Map;

public record HouseholdSpending(String countryCode, int year,
                                BigDecimal nominal, BigDecimal real, BigDecimal totalNominal,
                                Map<SpendingCategory, BigDecimal> otherReal) {
    public HouseholdSpending(String countryCode, int year,
                             BigDecimal nominal, BigDecimal real, BigDecimal totalNominal) {
        this(countryCode, year, nominal, real, totalNominal, Map.of());
    }
}
