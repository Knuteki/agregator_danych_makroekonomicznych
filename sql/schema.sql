-- ============================================================
-- Schema Oracle SQL: ETL Pipeline "Efekt Szminki"
-- ============================================================
-- Uruchom jako uzytkownik z uprawnieniami CREATE TABLE:
--   sqlplus system/oracle@localhost:1521:XE @sql/schema.sql
-- ============================================================

-- Tabela docelowa: jeden rekord per rok per kraj
CREATE TABLE EFEKT_SZMINKI_ANALIZA (
    ID                   NUMBER         GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    ROK                  NUMBER(4)      NOT NULL,
    KOD_KRAJU            VARCHAR2(5)    NOT NULL,

    -- Wskazniki makroekonomiczne (zrodlo: World Bank API)
    INFLACJA_PROC        NUMBER(10, 4),   -- CPI inflation (%)
    BEZROBOCIE_PROC      NUMBER(10, 4),   -- Unemployment rate (% sily roboczej)
    WZROST_PKB_PROC      NUMBER(10, 4),   -- Realny wzrost PKB (%)

    -- Dane box-office (zrodlo: TMDB API)
    BOX_OFFICE_USD       NUMBER(20, 2),   -- Suma przychodow top-N filmow (USD)
    LICZBA_FILMOW        NUMBER(5),       -- Liczba filmow uwzglednionych
    TOP_FILM             VARCHAR2(500),   -- Tytul filmu z najwyzszym revenue

    -- Metadane ETL
    DATA_ZALADOWANIA     DATE DEFAULT SYSDATE,  -- Timestamp pierwszego INSERT
    DATA_AKTUALIZACJI    DATE,                  -- Timestamp ostatniego UPDATE

    -- Klucz unikalny: jeden rekord per rok per kraj
    CONSTRAINT uk_rok_kraj UNIQUE (ROK, KOD_KRAJU)
);

-- Indeks na kolumnie ROK dla szybkiego przeszukiwania przedzialow czasowych
CREATE INDEX idx_efekt_rok ON EFEKT_SZMINKI_ANALIZA(ROK);

-- Indeks na kodzie kraju
CREATE INDEX idx_efekt_kraj ON EFEKT_SZMINKI_ANALIZA(KOD_KRAJU);

-- Komentarze do tabeli i kolumn (dokumentacja wewnatrz bazy)
COMMENT ON TABLE EFEKT_SZMINKI_ANALIZA IS
    'Zintegrowane dane makroekonomiczne i box-office do badania efektu szminki (Lipstick Effect). ETL Pipeline Java.';

COMMENT ON COLUMN EFEKT_SZMINKI_ANALIZA.ROK IS
    'Rok obserwacji (klucz czasu)';

COMMENT ON COLUMN EFEKT_SZMINKI_ANALIZA.KOD_KRAJU IS
    'Kod kraju ISO 3166-1 alpha-2 (np. PL, US, DE)';

COMMENT ON COLUMN EFEKT_SZMINKI_ANALIZA.INFLACJA_PROC IS
    'Stopa inflacji CPI w procentach (zrodlo: World Bank API, wskaznik FP.CPI.TOTL.ZG)';

COMMENT ON COLUMN EFEKT_SZMINKI_ANALIZA.BEZROBOCIE_PROC IS
    'Stopa bezrobocia jako % sily roboczej (zrodlo: World Bank API, wskaznik SL.UEM.TOTL.ZS)';

COMMENT ON COLUMN EFEKT_SZMINKI_ANALIZA.WZROST_PKB_PROC IS
    'Realny wzrost PKB w procentach (zrodlo: World Bank API, wskaznik NY.GDP.MKTP.KD.ZG)';

COMMENT ON COLUMN EFEKT_SZMINKI_ANALIZA.BOX_OFFICE_USD IS
    'Suma globalnych przychodow top-N filmow w danym roku w USD (zrodlo: TMDB API)';

COMMENT ON COLUMN EFEKT_SZMINKI_ANALIZA.TOP_FILM IS
    'Tytul filmu z najwyzszym przychodem box-office w danym roku';

-- Weryfikacja struktury tabeli
SELECT column_name, data_type, data_length, nullable
FROM   user_tab_columns
WHERE  table_name = 'EFEKT_SZMINKI_ANALIZA'
ORDER  BY column_id;

COMMIT;
