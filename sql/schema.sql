
CREATE TABLE EFEKT_SZMINKI_ANALIZA (
    ID                   NUMBER         GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    ROK                  NUMBER(4)      NOT NULL,
    KOD_KRAJU            VARCHAR2(5)    NOT NULL,

    INFLACJA_PROC        NUMBER(10, 4),
    BEZROBOCIE_PROC      NUMBER(10, 4),
    WZROST_PKB_PROC      NUMBER(10, 4),

    BOX_OFFICE_USD       NUMBER(20, 2),
    LICZBA_FILMOW        NUMBER(5),
    TOP_FILM             VARCHAR2(500),
    TOP_FILM_PRZYCHOD_USD NUMBER(20, 2),

    BEZROBOCIE_ZMIANA_PP       NUMBER(10, 4),
    PKB_OS_WZROST_PROC         NUMBER(10, 4),
    KONSUMPCJA_OS_WZROST_PROC  NUMBER(10, 4),
    LUDNOSC                    NUMBER(12),
    KULTURA_OS_EUR             NUMBER(14, 4),
    KULTURA_OS_EUR2020         NUMBER(14, 4),
    KULTURA_WZROST_PROC        NUMBER(10, 4),
    KULTURA_UDZIAL_PROC        NUMBER(10, 4),
    KULTURA_UDZIAL_ZMIANA_PP   NUMBER(10, 4),
    BOX_OFFICE_USD2010         NUMBER(20, 2),
    BOX_OFFICE_WZROST_PROC     NUMBER(14, 4),
    ROK_PANDEMII               VARCHAR2(3),
    SPOWOLNIENIE               VARCHAR2(3),
    PODSTAWA_OCENY             VARCHAR2(20),
    EFEKT_SZMINKI              VARCHAR2(20),
    POLA_UZUPELNIONE           VARCHAR2(100),

    RODZAJ_WYDARZENIA          VARCHAR2(30),
    WYDARZENIE                 VARCHAR2(300),

    OCENIANY_WZROST_PROC           NUMBER(14, 4),
    ZWYKLY_WZROST_PROC             NUMBER(14, 4),
    ODCHYLENIE_PP                  NUMBER(14, 4),
    ODCHYLENIE_WZGL_KONSUMPCJI_PP  NUMBER(14, 4),
    MALE_PRZYJEMNOSCI_ODCH_PP      NUMBER(14, 4),
    DUZE_ZAKUPY_ODCH_PP            NUMBER(14, 4),
    SAMOCHODY_WZROST_PROC          NUMBER(14, 4),
    WYCIECZKI_WZROST_PROC          NUMBER(14, 4),
    HIGIENA_KOSMETYKI_WZROST_PROC  NUMBER(14, 4),
    GASTRONOMIA_WZROST_PROC        NUMBER(14, 4),
    POKRYCIE_SWIATA_PROC           NUMBER(14, 4),

    DATA_ZALADOWANIA     DATE DEFAULT SYSDATE,
    DATA_AKTUALIZACJI    DATE,

    CONSTRAINT uk_rok_kraj UNIQUE (ROK, KOD_KRAJU)
);

CREATE INDEX idx_efekt_rok ON EFEKT_SZMINKI_ANALIZA(ROK);

CREATE INDEX idx_efekt_kraj ON EFEKT_SZMINKI_ANALIZA(KOD_KRAJU);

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

COMMENT ON COLUMN EFEKT_SZMINKI_ANALIZA.TOP_FILM_PRZYCHOD_USD IS
    'Globalny przychod filmu TOP_FILM w USD (zrodlo: TMDB API)';

SELECT column_name, data_type, data_length, nullable
FROM   user_tab_columns
WHERE  table_name = 'EFEKT_SZMINKI_ANALIZA'
ORDER  BY column_id;

COMMIT;
