package com.agregator;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CliArgsTest {

    private static CliArgs parse(String... args) { return CliArgs.parse(args, 2026, 2000); }

    @Test
    void usesDefaultRange() {
        assertEquals(new CliArgs(2000, 2025, null), parse());
    }

    @Test
    void parsesAllArguments() {
        assertEquals(new CliArgs(2010, 2020, "PL,US"),
                parse("--start-year", "2020", "--end-year", "2010", "--countries", "PL,US"));
    }

    @Test
    void rejectsInvalidArguments() {
        assertThrows(IllegalArgumentException.class, () -> parse("--start-year", "abc"));
        assertThrows(IllegalArgumentException.class, () -> parse("--start-year"));
        assertThrows(IllegalArgumentException.class, () -> parse("--kraj", "PL"));
        assertThrows(IllegalArgumentException.class,
                () -> parse("--start-year", "2030", "--end-year", "2035"));
    }

    @Test
    void parsesCountryList() {
        assertEquals(List.of("PL", "DE", "USA"), CliArgs.parseCountries(" pl, DE;usa,PL "));
        assertThrows(IllegalArgumentException.class, () -> CliArgs.parseCountries(" , "));
        assertThrows(IllegalArgumentException.class, () -> CliArgs.parseCountries("PL/../x"));
    }
}
