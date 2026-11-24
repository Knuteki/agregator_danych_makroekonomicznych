package com.agregator.model;

import java.math.BigDecimal;

/**
 * Wydatki gospodarstw domowych jednego kraju w jednym roku (Eurostat, mln EUR).
 *
 * @param nominal      uslugi kulturalne (COICOP 2018: CP096), ceny biezace
 * @param real         uslugi kulturalne, ceny stale 2020
 * @param totalNominal cala konsumpcja gospodarstw, ceny biezace
 */
public record CultureSpending(String countryCode, int year,
                              BigDecimal nominal, BigDecimal real, BigDecimal totalNominal) {}
