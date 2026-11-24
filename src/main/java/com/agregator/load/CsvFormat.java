package com.agregator.load;

/** Format pliku CSV: separator kolumn i znak dziesietny. */
public enum CsvFormat {
    /** Przecinek + kropka dziesietna (Python, R, angielskie arkusze). */
    STANDARD(',', '.'),
    /** Srednik + przecinek dziesietny (arkusze z polskimi ustawieniami). */
    PL(';', ',');

    final char separator;
    final char decimalPoint;

    CsvFormat(char separator, char decimalPoint) {
        this.separator = separator;
        this.decimalPoint = decimalPoint;
    }

    /** @throws IllegalArgumentException dla wartosci innej niz "pl" / "standard" */
    public static CsvFormat parse(String value) {
        for (CsvFormat format : values()) {
            if (format.name().equalsIgnoreCase(value.trim())) return format;
        }
        throw new IllegalArgumentException("csv.format musi byc 'pl' lub 'standard', jest: " + value);
    }
}
