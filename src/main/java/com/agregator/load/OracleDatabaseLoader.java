package com.agregator.load;

import com.agregator.model.AgregatedRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.*;
import java.util.List;

/**
 * Warstwa Load – zapis danych do bazy Oracle SQL przez JDBC.
 *
 * Strategia zapisu: UPSERT (Oracle MERGE INTO)
 *   – jesli rekord (rok + kraj) juz istnieje, aktualizuje go
 *   – jesli nie istnieje, wstawia nowy wiersz
 *
 * Optymalizacja: Batch Insert (PreparedStatement.addBatch())
 *   – zamiast N pojedynczych INSERT-ow, wykonuje je w paczkach po batchSize
 *   – znaczaco redukuje liczbe round-tripow do bazy danych
 *
 * Tabela docelowa: EFEKT_SZMINKI_ANALIZA (patrz sql/schema.sql)
 *
 * Etap 4 – warstwa Load.
 */
public class OracleDatabaseLoader {

    private static final Logger log = LoggerFactory.getLogger(OracleDatabaseLoader.class);

    /**
     * Oracle MERGE INTO – UPSERT w jednej instrukcji SQL.
     * Parametry: 1-2 = klucz (rok, kraj) | 3-8 = dane UPDATE | 9-16 = dane INSERT
     */
    private static final String MERGE_SQL =
        "MERGE INTO EFEKT_SZMINKI_ANALIZA dst " +
        "USING (SELECT ? AS rok, ? AS kod_kraju FROM dual) src " +
        "ON (dst.ROK = src.rok AND dst.KOD_KRAJU = src.kod_kraju) " +
        "WHEN MATCHED THEN UPDATE SET " +
        "  dst.INFLACJA_PROC    = ?, " +
        "  dst.BEZROBOCIE_PROC  = ?, " +
        "  dst.WZROST_PKB_PROC  = ?, " +
        "  dst.BOX_OFFICE_USD   = ?, " +
        "  dst.LICZBA_FILMOW    = ?, " +
        "  dst.TOP_FILM         = ?, " +
        "  dst.DATA_AKTUALIZACJI = SYSDATE " +
        "WHEN NOT MATCHED THEN INSERT " +
        "  (ROK, KOD_KRAJU, INFLACJA_PROC, BEZROBOCIE_PROC, WZROST_PKB_PROC, " +
        "   BOX_OFFICE_USD, LICZBA_FILMOW, TOP_FILM, DATA_ZALADOWANIA) " +
        "VALUES (?, ?, ?, ?, ?, ?, ?, ?, SYSDATE)";

    private final String jdbcUrl;
    private final String username;
    private final String password;
    private final int batchSize;

    public OracleDatabaseLoader(String jdbcUrl, String username,
                                String password, int batchSize) {
        this.jdbcUrl   = jdbcUrl;
        this.username  = username;
        this.password  = password;
        this.batchSize = batchSize;
    }

    /**
     * Zapisuje liste AgregatedRecord do bazy Oracle w trybie UPSERT.
     * Wykonuje MERGE INTO w paczkach po {@code batchSize} rekordow.
     *
     * @param records gotowe rekordy do zapisu
     * @return laczna liczba zaafektowanych wierszy
     * @throws RuntimeException jesli wystapi blad JDBC
     */
    public int loadRecords(List<AgregatedRecord> records) {
        log.info("[DB] Start zapisu {} rekordow do Oracle (batchSize={})",
                records.size(), batchSize);

        int totalAffected = 0;

        try (Connection conn = DriverManager.getConnection(jdbcUrl, username, password);
             PreparedStatement ps = conn.prepareStatement(MERGE_SQL)) {

            conn.setAutoCommit(false);  // transakcja manualna

            for (int i = 0; i < records.size(); i++) {
                AgregatedRecord r = records.get(i);
                bindParameters(ps, r);
                ps.addBatch();

                // Wykonaj batch co batchSize rekordow
                if ((i + 1) % batchSize == 0) {
                    int[] counts = ps.executeBatch();
                    int batchAffected = sumCounts(counts);
                    totalAffected += batchAffected;
                    log.debug("[DB] Batch {}/{} wykonany ({} wierszy)",
                            (i + 1) / batchSize,
                            (int) Math.ceil((double) records.size() / batchSize),
                            batchAffected);
                }
            }

            // Wykonaj pozostale rekordy (ostatni niekompletny batch)
            int[] remaining = ps.executeBatch();
            totalAffected += sumCounts(remaining);

            conn.commit();
            log.info("[DB] Zapis zakonczone. Lacznie {} wierszy UPSERT.", totalAffected);

        } catch (SQLException e) {
            log.error("[DB] Blad JDBC: SQLState={}, kod={}, msg={}",
                    e.getSQLState(), e.getErrorCode(), e.getMessage());
            throw new RuntimeException("Blad zapisu do bazy Oracle SQL", e);
        }

        return totalAffected;
    }

    // ----------------------------------------------------------------
    // Metody pomocnicze – prywatne
    // ----------------------------------------------------------------

    /**
     * Wiaze parametry PreparedStatement dla jednego rekordu.
     * Kolejnosc musi odpowiadac MERGE_SQL powyzej.
     */
    private void bindParameters(PreparedStatement ps, AgregatedRecord r) throws SQLException {
        // --- Klucz USING (1-2) ---
        ps.setInt(1, r.getYear());
        ps.setString(2, r.getCountryCode());

        // --- WHEN MATCHED UPDATE (3-8) ---
        ps.setBigDecimal(3, r.getInflationRate());
        ps.setBigDecimal(4, r.getUnemploymentRate());
        ps.setBigDecimal(5, r.getGdpGrowthRate());
        ps.setBigDecimal(6, r.getTotalBoxOfficeUSD());
        ps.setInt(7, r.getMoviesCount() != null ? r.getMoviesCount() : 0);
        ps.setString(8, r.getTopMovieTitle());

        // --- WHEN NOT MATCHED INSERT (9-16) ---
        ps.setInt(9,  r.getYear());
        ps.setString(10, r.getCountryCode());
        ps.setBigDecimal(11, r.getInflationRate());
        ps.setBigDecimal(12, r.getUnemploymentRate());
        ps.setBigDecimal(13, r.getGdpGrowthRate());
        ps.setBigDecimal(14, r.getTotalBoxOfficeUSD());
        ps.setInt(15, r.getMoviesCount() != null ? r.getMoviesCount() : 0);
        ps.setString(16, r.getTopMovieTitle());
    }

    /**
     * Sumuje tablice wynikow batch-a.
     * Statement.SUCCESS_NO_INFO = -2 jest traktowane jako 1 (sukces bez licznika).
     */
    private int sumCounts(int[] counts) {
        int sum = 0;
        for (int c : counts) {
            sum += (c >= 0) ? c : 1; // SUCCESS_NO_INFO
        }
        return sum;
    }
}
