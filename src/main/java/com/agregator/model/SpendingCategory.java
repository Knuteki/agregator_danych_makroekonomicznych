package com.agregator.model;

/**
 * Kategorie wydatkow gospodarstw (Eurostat, COICOP 2018) porownywane z kultura.
 * Efekt szminki to przesuniecie z duzych zakupow na male przyjemnosci.
 */
public enum SpendingCategory {
    CARS("CP071", "cars", false),
    HOLIDAYS("CP098", "holidays", false),
    PERSONAL_CARE("CP131", "personalCare", true),
    RESTAURANTS("CP111", "restaurants", true);

    private final String coicop;
    private final String key;
    private final boolean smallPleasure;

    SpendingCategory(String coicop, String key, boolean smallPleasure) {
        this.coicop = coicop;
        this.key = key;
        this.smallPleasure = smallPleasure;
    }

    public String coicop() { return coicop; }

    /** Nazwa pola w danych dashboardu. */
    public String key() { return key; }

    public boolean smallPleasure() { return smallPleasure; }
}
