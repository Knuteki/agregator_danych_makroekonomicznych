package com.agregator.load;

public enum CsvFormat {
    STANDARD(',', '.'),

    PL(';', ',');

    final char separator;
    final char decimalPoint;

    CsvFormat(char separator, char decimalPoint) {
        this.separator = separator;
        this.decimalPoint = decimalPoint;
    }

    public static CsvFormat parse(String value) {
        for (CsvFormat format : values()) {
            if (format.name().equalsIgnoreCase(value.trim())) return format;
        }
        throw new IllegalArgumentException("csv.format musi byc 'pl' lub 'standard', jest: " + value);
    }
}
