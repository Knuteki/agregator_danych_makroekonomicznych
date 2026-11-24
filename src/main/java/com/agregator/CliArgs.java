package com.agregator;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Argumenty CLI. Nieprawidlowe wartosci zglaszane sa jako IllegalArgumentException.
 *
 * @param countries surowa lista krajow albo null, jesli nie podano --countries
 */
record CliArgs(int startYear, int endYear, String countries) {

    private static final int MIN_YEAR = 1960; // poczatek danych World Bank

    static CliArgs parse(String[] args, int currentYear, int defaultStartYear) {
        int endYear = currentYear - 1; // dane za poprzedni rok sa zwykle kompletne
        Integer startYear = null;
        String countries = null;

        for (int i = 0; i < args.length; i += 2) {
            if (i + 1 >= args.length) {
                throw new IllegalArgumentException("brak wartosci dla " + args[i]);
            }
            String value = args[i + 1];
            switch (args[i]) {
                case "--start-year" -> startYear = parseYear(value);
                case "--end-year"   -> endYear = parseYear(value);
                case "--countries"  -> countries = value;
                default -> throw new IllegalArgumentException("nieznany argument " + args[i]);
            }
        }

        int start = startYear != null ? startYear : Math.min(defaultStartYear, endYear);
        if (start > endYear) {
            int tmp = start;
            start = endYear;
            endYear = tmp;
        }
        if (endYear > currentYear) endYear = currentYear;
        start = Math.max(start, MIN_YEAR);
        if (start > endYear) {
            throw new IllegalArgumentException("zakres lat poza " + MIN_YEAR + "–" + currentYear);
        }
        return new CliArgs(start, endYear, countries);
    }

    /** "pl, DE;us" -> [PL, DE, US]. Separatory: przecinek, srednik, biale znaki. */
    static List<String> parseCountries(String raw) {
        List<String> codes = Arrays.stream(raw.split("[,;\\s]+"))
                .filter(s -> !s.isEmpty())
                .map(s -> s.toUpperCase(Locale.ROOT))
                .distinct()
                .toList();
        if (codes.isEmpty()) {
            throw new IllegalArgumentException("pusta lista krajow");
        }
        for (String code : codes) {
            if (!code.matches("[A-Z0-9]{2,3}")) {
                throw new IllegalArgumentException("nieprawidlowy kod kraju: " + code);
            }
        }
        return codes;
    }

    private static int parseYear(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("nieprawidlowy rok: " + value);
        }
    }
}
