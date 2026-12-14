package com.agregator.model;

/**
 * Ocena efektu szminki w danym roku i kraju. "Zwykle tempo" to mediana wzrostu
 * w latach bez spowolnienia i bez pandemii w tym samym kraju.
 */
public enum LipstickEffect {
    /** Spowolnienie, wydatki realnie wzrosly i to szybciej niz zwykle. */
    TAK,
    /** Spowolnienie, nie spelniono TAK, ale na tle calej konsumpcji bylo lepiej niz zwykle. */
    CZESCIOWY,
    /** Spowolnienie, a wydatki nie wypadly lepiej niz zwykle. */
    NIE,
    /** Nie bylo spowolnienia – nie ma czego oceniac. */
    BRAK_SPOWOLNIENIA,
    /** Za malo danych. */
    BRAK_DANYCH,
    /** Rok zaklocony pandemia. */
    PANDEMIA,
    /** Wojna na terenie kraju – nie ma czego porownywac. */
    WOJNA
}
