package com.agregator.model;

import java.util.Set;

public record EconomicEvent(int fromYear, int toYear, EventType type, Set<String> countries, String name) {
    public boolean applies(String countryCode, int year) {
        return year >= fromYear && year <= toYear
                && (countries.contains("*") || countries.contains(countryCode));
    }
}
