package com.agregator.load;

import com.agregator.model.AgregatedRecord;
import com.agregator.model.SpendingCategory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.sql.*;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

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

    /** Kolumna: nazwa, typ CAST (tekst zawsze 4000 – krotszy CAST po cichu obcina) i odczyt z rekordu. */
    private record Column(String name, String type, Function<AgregatedRecord, Object> value) {}

    /** Klucz MERGE. */
    private static final List<Column> KEYS = List.of(
        new Column("ROK", "NUMBER", r -> BigDecimal.valueOf(r.getYear())),
        new Column("KOD_KRAJU", "VARCHAR2(4000)", AgregatedRecord::getCountryCode));

    /** Kolumny danych – jedyne miejsce, ktore trzeba zmienic, dodajac kolumne. */
    private static final List<Column> DATA = List.of(
        new Column("INFLACJA_PROC", "NUMBER", AgregatedRecord::getInflationRate),
        new Column("BEZROBOCIE_PROC", "NUMBER", AgregatedRecord::getUnemploymentRate),
        new Column("WZROST_PKB_PROC", "NUMBER", AgregatedRecord::getGdpGrowthRate),
        new Column("BOX_OFFICE_USD", "NUMBER", AgregatedRecord::getTotalBoxOfficeUSD),
        new Column("LICZBA_FILMOW", "NUMBER", r -> BigDecimal.valueOf(r.getMoviesCount() != null ? r.getMoviesCount() : 0)),
        new Column("TOP_FILM", "VARCHAR2(4000)", AgregatedRecord::getTopMovieTitle),
        new Column("TOP_FILM_PRZYCHOD_USD", "NUMBER", AgregatedRecord::getTopMovieRevenueUSD),
        new Column("BEZROBOCIE_ZMIANA_PP", "NUMBER", AgregatedRecord::getUnemploymentChange),
        new Column("PKB_OS_WZROST_PROC", "NUMBER", AgregatedRecord::getGdpPerCapitaGrowth),
        new Column("KONSUMPCJA_OS_WZROST_PROC", "NUMBER", AgregatedRecord::getConsumptionPerCapitaGrowth),
        new Column("LUDNOSC", "NUMBER", AgregatedRecord::getPopulation),
        new Column("KULTURA_OS_EUR", "NUMBER", AgregatedRecord::getCulturePerCapitaEUR),
        new Column("KULTURA_OS_EUR2020", "NUMBER", AgregatedRecord::getCultureRealPerCapitaEUR),
        new Column("KULTURA_WZROST_PROC", "NUMBER", AgregatedRecord::getCultureRealGrowthPct),
        new Column("KULTURA_UDZIAL_PROC", "NUMBER", AgregatedRecord::getCultureSharePct),
        new Column("KULTURA_UDZIAL_ZMIANA_PP", "NUMBER", AgregatedRecord::getCultureShareChange),
        new Column("BOX_OFFICE_USD2010", "NUMBER", AgregatedRecord::getBoxOfficeRealUSD),
        new Column("BOX_OFFICE_WZROST_PROC", "NUMBER", AgregatedRecord::getBoxOfficeRealGrowthPct),
        new Column("ROK_PANDEMII", "VARCHAR2(4000)", r -> yesNo(r.getPandemicYear())),
        new Column("SPOWOLNIENIE", "VARCHAR2(4000)", r -> yesNo(r.getEconomicSlowdown())),
        new Column("PODSTAWA_OCENY", "VARCHAR2(4000)", AgregatedRecord::getLipstickBasis),
        new Column("EFEKT_SZMINKI", "VARCHAR2(4000)", r -> r.getLipstickEffect() != null ? r.getLipstickEffect().name() : null),
        new Column("OCENIANY_WZROST_PROC", "NUMBER", AgregatedRecord::getAssessedGrowthPct),
        new Column("ZWYKLY_WZROST_PROC", "NUMBER", AgregatedRecord::getUsualGrowthPct),
        new Column("ODCHYLENIE_PP", "NUMBER", AgregatedRecord::getExcessGrowthPp),
        new Column("ODCHYLENIE_WZGL_KONSUMPCJI_PP", "NUMBER", AgregatedRecord::getRelativeExcessPp),
        new Column("MALE_PRZYJEMNOSCI_ODCH_PP", "NUMBER", AgregatedRecord::getSmallPleasuresExcessPp),
        new Column("DUZE_ZAKUPY_ODCH_PP", "NUMBER", AgregatedRecord::getBigPurchasesExcessPp),
        new Column("SAMOCHODY_WZROST_PROC", "NUMBER", r -> r.getCategoryGrowth().get(SpendingCategory.CARS)),
        new Column("WYCIECZKI_WZROST_PROC", "NUMBER", r -> r.getCategoryGrowth().get(SpendingCategory.HOLIDAYS)),
        new Column("HIGIENA_KOSMETYKI_WZROST_PROC", "NUMBER", r -> r.getCategoryGrowth().get(SpendingCategory.PERSONAL_CARE)),
        new Column("GASTRONOMIA_WZROST_PROC", "NUMBER", r -> r.getCategoryGrowth().get(SpendingCategory.RESTAURANTS)),
        new Column("RODZAJ_WYDARZENIA", "VARCHAR2(4000)", r -> r.getEventType() != null ? r.getEventType().name() : null),
        new Column("WYDARZENIE", "VARCHAR2(4000)", AgregatedRecord::getEventName),
        new Column("POLA_UZUPELNIONE", "VARCHAR2(4000)", r -> String.join("|", r.getImputedFields())));

    private static final List<Column> ALL =
            Stream.concat(KEYS.stream(), DATA.stream()).toList();

    private static final String MERGE_SQL =
        "MERGE INTO EFEKT_SZMINKI_ANALIZA dst USING (SELECT " +
        join(ALL, c -> "CAST(? AS " + c.type() + ") AS " + c.name(), ", ") + " FROM dual) src ON (" +
        join(KEYS, c -> "dst." + c.name() + " = src." + c.name(), " AND ") + ") " +
        "WHEN MATCHED THEN UPDATE SET " +
        join(DATA, c -> "dst." + c.name() + " = src." + c.name(), ", ") +
        ", dst.DATA_AKTUALIZACJI = SYSDATE " +
        "WHEN NOT MATCHED THEN INSERT (" + join(ALL, Column::name, ", ") + ", DATA_ZALADOWANIA) " +
        "VALUES (" + join(ALL, c -> "src." + c.name(), ", ") + ", SYSDATE)";

    private static String join(List<Column> columns, Function<Column, String> f, String separator) {
        return columns.stream().map(f).collect(Collectors.joining(separator));
    }

    private static String yesNo(Boolean value) {
        return value == null ? null : value ? "TAK" : "NIE";
    }

    private final String jdbcUrl;
    private final String username;
    private final String password;
    private final int batchSize;

    public OracleDatabaseLoader(String jdbcUrl, String username,
                                String password, int batchSize) {
        this.jdbcUrl   = jdbcUrl;
        this.username  = username;
        this.password  = password;
        if (batchSize < 1) throw new IllegalArgumentException("batchSize musi byc >= 1");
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

        try (Connection conn = DriverManager.getConnection(jdbcUrl, username, password)) {
            conn.setAutoCommit(false);
            try {
                totalAffected = upsertAll(conn, records);
                conn.commit();
            } catch (SQLException | RuntimeException e) {
                conn.rollback();
                throw e;
            }
            log.info("[DB] Zapis zakonczony. Lacznie {} wierszy UPSERT.", totalAffected);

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

    private int upsertAll(Connection conn, List<AgregatedRecord> records) throws SQLException {
        int affected = 0;
        try (PreparedStatement ps = conn.prepareStatement(MERGE_SQL)) {
            for (int i = 0; i < records.size(); i++) {
                bindParameters(ps, records.get(i));
                ps.addBatch();
                if ((i + 1) % batchSize == 0 || i == records.size() - 1) {
                    affected += sumCounts(ps.executeBatch());
                    log.debug("[DB] Wykonano {}/{} rekordow", i + 1, records.size());
                }
            }
        }
        return affected;
    }

    private void bindParameters(PreparedStatement ps, AgregatedRecord r) throws SQLException {
        for (int i = 0; i < ALL.size(); i++) {
            Column column = ALL.get(i);
            Object value = column.value().apply(r);
            if ("NUMBER".equals(column.type())) {
                ps.setBigDecimal(i + 1, (BigDecimal) value);
            } else {
                ps.setString(i + 1, (String) value);
            }
        }
    }

    /**
     * Sumuje tablice wynikow batch-a.
     * Statement.SUCCESS_NO_INFO = -2 jest traktowane jako 1 (sukces bez licznika).
     */
    private int sumCounts(int[] counts) {
        int sum = 0;
        for (int c : counts) {
            sum += (c >= 0) ? c : 1;
        }
        return sum;
    }
}
