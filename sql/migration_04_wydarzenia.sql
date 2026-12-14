-- Uruchom raz, jesli tabela juz istnieje (po migration_03_trend.sql).
ALTER TABLE EFEKT_SZMINKI_ANALIZA ADD (
    RODZAJ_WYDARZENIA          VARCHAR2(30),
    WYDARZENIE                 VARCHAR2(300)
);
