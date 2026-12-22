package com.agregator.load;

import com.agregator.model.AgregatedRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CsvExporterTest {

    @Test
    void writesCountryCodesBomAndPlainNumbers(@TempDir Path dir) throws Exception {
        Path csv = dir.resolve("sub/out.csv");
        new CsvExporter(csv.toString(), CsvFormat.STANDARD, 10).exportToCsv(List.of(
                new AgregatedRecord(2020, "US", null, BigDecimal.ONE, BigDecimal.ONE,
                        new BigDecimal("1E+9"), 2, "Amélie, \"X\""),
                new AgregatedRecord(2020, "DE", null, null, null, null, 0, "N/A")));

        List<String> lines = Files.readAllLines(csv);
        assertTrue(lines.get(0).startsWith("﻿year,country_code,"));
        assertTrue(lines.get(1).startsWith("2020,US,,1,1,1000000000,2,\"Amélie, \"\"X\"\"\","), lines.get(1));
        assertTrue(lines.get(2).startsWith("2020,DE,"));
        assertFalse(Files.exists(dir.resolve("sub/out.csv.tmp")));
    }

    @Test
    void writesPolishFormat(@TempDir Path dir) throws Exception {
        AgregatedRecord r = new AgregatedRecord(2020, "PL", new BigDecimal("3.5"), null, null,
                new BigDecimal("30.00"), 3, "A; B, C");
        r.setTopMovieRevenueUSD(new BigDecimal("20.50"));
        Path csv = dir.resolve("out.csv");
        new CsvExporter(csv.toString(), CsvFormat.parse("pl"), 3).exportToCsv(List.of(r));

        List<String> lines = Files.readAllLines(csv);
        assertTrue(lines.get(0).endsWith(
                ";world_coverage_pct;event_type;event_name;imputed_fields;created_at"));
        assertTrue(lines.get(0).contains(";lipstick_basis;lipstick_effect;assessed_growth_pct;"));
        assertTrue(lines.get(0).contains(
                ";top3_box_office_usd;movies_count;top_movie_title;top_movie_revenue_usd;"));
        assertEquals(39, lines.get(0).split(";").length);
        assertTrue(lines.get(1).startsWith("2020;PL;3,5;;;30,00;3;\"A; B, C\";20,50;"), lines.get(1));
        assertThrows(IllegalArgumentException.class, () -> CsvFormat.parse("xx"));
    }
}
