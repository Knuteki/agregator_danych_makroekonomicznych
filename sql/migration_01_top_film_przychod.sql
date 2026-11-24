-- Uruchom raz, jesli tabela EFEKT_SZMINKI_ANALIZA juz istnieje
-- (nowe instalacje: wystarczy schema.sql).
ALTER TABLE EFEKT_SZMINKI_ANALIZA ADD (TOP_FILM_PRZYCHOD_USD NUMBER(20, 2));

COMMENT ON COLUMN EFEKT_SZMINKI_ANALIZA.TOP_FILM_PRZYCHOD_USD IS
    'Globalny przychod filmu TOP_FILM w USD (zrodlo: TMDB API)';
