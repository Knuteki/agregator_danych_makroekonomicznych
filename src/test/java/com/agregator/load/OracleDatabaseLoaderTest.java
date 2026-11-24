package com.agregator.load;

import com.agregator.model.AgregatedRecord;
import com.agregator.model.LipstickEffect;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** MERGE na H2 w trybie Oracle, na tabeli z prawdziwego sql/schema.sql. */
class OracleDatabaseLoaderTest {

    private static final String URL = "jdbc:h2:mem:etl;MODE=Oracle;DB_CLOSE_DELAY=-1";

    @Test
    void insertsThenUpdatesAndRollsBack() throws Exception {
        String schema = Files.readString(Path.of("sql/schema.sql"));
        int from = schema.indexOf("CREATE TABLE EFEKT");
        String ddl = schema.substring(from, schema.indexOf(");", from) + 1);

        try (Connection c = DriverManager.getConnection(URL, "sa", "")) {
            c.createStatement().execute(ddl);

            AgregatedRecord pl = record("PL");
            AgregatedRecord us = record("US");
            pl.setLipstickEffect(LipstickEffect.TAK);
            pl.setEconomicSlowdown(true);
            pl.setImputedFields(Set.of("gdp"));
            OracleDatabaseLoader loader = new OracleDatabaseLoader(URL, "sa", "", 1);
            loader.loadRecords(List.of(pl, us));
            pl.setTopMovieRevenueUSD(new BigDecimal("7.50"));
            loader.loadRecords(List.of(pl, us));

            ResultSet rs = c.createStatement().executeQuery(
                    "SELECT * FROM EFEKT_SZMINKI_ANALIZA ORDER BY KOD_KRAJU");
            assertTrue(rs.next());
            assertEquals("TAK", rs.getString("EFEKT_SZMINKI"));
            assertEquals("TAK", rs.getString("SPOWOLNIENIE"));
            assertEquals("gdp", rs.getString("POLA_UZUPELNIONE"));
            assertEquals(0, new BigDecimal("7.5").compareTo(rs.getBigDecimal("TOP_FILM_PRZYCHOD_USD")));
            assertEquals(0, new BigDecimal("1.5").compareTo(rs.getBigDecimal("INFLACJA_PROC")));
            assertNotNull(rs.getObject("DATA_AKTUALIZACJI"));
            assertTrue(rs.next());
            assertNull(rs.getString("EFEKT_SZMINKI"));
            assertFalse(rs.next(), "UPSERT nie moze dublowac wierszy");

            // blad drugiego rekordu cofa takze pierwszy
            AgregatedRecord bad = record("ZA_DLUGI_KOD");
            assertThrows(RuntimeException.class, () -> loader.loadRecords(List.of(record("DE"), bad)));
            ResultSet n = c.createStatement().executeQuery("SELECT COUNT(*) FROM EFEKT_SZMINKI_ANALIZA");
            n.next();
            assertEquals(2, n.getInt(1));
        }
    }

    private static AgregatedRecord record(String country) {
        return new AgregatedRecord(2009, country, new BigDecimal("1.5"), null, null,
                BigDecimal.TEN, 10, "Film");
    }
}
