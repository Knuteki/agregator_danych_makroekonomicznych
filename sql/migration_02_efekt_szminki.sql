-- Uruchom raz, jesli tabela juz istnieje (po migration_01_top_film_przychod.sql).
ALTER TABLE EFEKT_SZMINKI_ANALIZA ADD (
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
    POLA_UZUPELNIONE           VARCHAR2(100)
);
