package com.agregator.model;

/** Ocena efektu szminki w danym roku i kraju. */
public enum LipstickEffect {
    /** Spowolnienie i realny wzrost wydatkow na osobe. */
    TAK,
    /** Spowolnienie, wydatki nie wzrosly, ale zyskaly wzgledem calej konsumpcji. */
    CZESCIOWY,
    /** Spowolnienie, wydatki nie wzrosly i stracily wzgledem calej konsumpcji. */
    NIE,
    /** Nie bylo spowolnienia – nie ma czego oceniac. */
    BRAK_SPOWOLNIENIA,
    /** Za malo danych. */
    BRAK_DANYCH,
    /** Rok zaklocony pandemia. */
    PANDEMIA
}
