package com.agregator.model;

/** Rodzaj wydarzenia obnizajacego aktywnosc ekonomiczna (patrz events.csv). */
public enum EventType {
    /** Wydatki nie pokazuja wtedy wyboru ludzi, wiec rok jest wylaczony z oceny. */
    WOJNA_W_KRAJU,
    KRYZYS_FINANSOWY,
    KRYZYS_STREFY_EURO,
    WSTRZAS_2001,
    WOJNA_I_ENERGIA
}
