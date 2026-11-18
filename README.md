# ETL Pipeline – Efekt Szminki 💄📈

> **Automatyczny procesor danych (ETL)** łączący wskaźniki makroekonomiczne  
> z danymi box-office kinowego w celu zbadania tzw. **Efektu Szminki** (*Lipstick Effect*).

---

## Hipoteza badawcza

W okresach spowolnienia gospodarczego konsumenci rezygnują z dużych zakupów,
ale częściej sięgają po drobne przyjemności (kino, kosmetyki).

Aplikacja umożliwia analizę korelacji między:

| Dane makroekonomiczne | Dane box-office |
|-----------------------|----------------|
| Inflacja CPI (%) | Suma przychodów top-10 filmów (USD) |
| Stopa bezrobocia (%) | Tytuł #1 hit kinowy roku |
| Realny wzrost PKB (%) | Liczba uwzględnionych filmów |

**Źródła danych:** [World Bank Open Data API](https://datahelpdesk.worldbank.org/) + [TMDB API](https://developer.themoviedb.org/docs)

---

## Architektura – ETL Pipeline

```mermaid
flowchart TD
    A["World Bank API\nInflacja / Bezrobocie / PKB"] -->|"HTTP + CompletableFuture"| E
    B["TMDB API\nTop Box-Office"] -->|"HTTP + CompletableFuture"| E

    subgraph E ["EXTRACT (równolegle)"]
        WB["WorldBankClient\njava.net.http.HttpClient"]
        TM["TmdbClient\njava.net.http.HttpClient"]
    end

    E -->|"Lista MacroIndicator\nLista MovieData"| T

    subgraph T ["TRANSFORM (RAM)"]
        DC["DataCleaner\nDuplikaty / Outliery / Imputation"]
        DM["DataMerger\nMerge by year key"]
        DC --> DM
    end

    T -->|"Lista AgregatedRecord"| L

    subgraph L ["LOAD"]
        DB[("Oracle SQL\nEFEKT_SZMINKI_ANALIZA\nBatch MERGE INTO")]
        CSV[("efekt_szminki_output.csv\nOpenCSV")]
    end
```

---

## Struktura projektu

```
src/main/java/com/agregator/
├── Main.java                      # Punkt wejścia + CLI (--start-year / --end-year)
├── extract/
│   ├── WorldBankClient.java       # HTTP → World Bank API (inflacja, bezrobocie, PKB)
│   └── TmdbClient.java            # HTTP → TMDB API (box-office filmowy)
├── transform/
│   ├── DataCleaner.java           # Deduplication, imputation, outlier removal
│   └── DataMerger.java            # Merge makro + filmy wg klucza roku
├── load/
│   ├── OracleDatabaseLoader.java  # JDBC Batch UPSERT (MERGE INTO Oracle)
│   └── CsvExporter.java           # Eksport do .csv (OpenCSV)
└── model/
    ├── MacroIndicator.java        # POJO: dane makroekonomiczne
    ├── MovieData.java             # POJO: dane filmowe z TMDB
    └── AgregatedRecord.java       # POJO: zunifikowany rekord wyjściowy

src/test/java/com/agregator/
└── transform/
    ├── DataCleanerTest.java       # JUnit 5: 8 testów czyszczenia danych
    └── DataMergerTest.java        # JUnit 5: 6 testów scalania danych

src/main/resources/
├── config.properties              # Konfiguracja (klucz API, URL Oracle, ścieżki)
└── logback.xml                    # Logowanie (konsola + plik rotacyjny 10MB/30dni)

sql/
└── schema.sql                     # DDL: CREATE TABLE EFEKT_SZMINKI_ANALIZA
```

---

## Wymagania

| Wymaganie | Wersja |
|-----------|--------|
| Java JDK | **17+** |
| Apache Maven | **3.8+** |
| Oracle Database *(opcjonalnie)* | XE 21c / 23c |
| Klucz TMDB API | darmowy |

---

## Konfiguracja

### 1. Klucz TMDB API (wymagany)

Zarejestruj się na [themoviedb.org/settings/api](https://www.themoviedb.org/settings/api) i wklej klucz:

```properties
# src/main/resources/config.properties
tmdb.api.key=TWOJ_KLUCZ_API_TUTAJ
```

### 2. Baza Oracle *(opcjonalne)*

Jeśli nie masz Oracle, ustaw `skip.database=true` – pipeline wygeneruje tylko CSV:

```properties
skip.database=true
```

Jeśli masz Oracle, uruchom schemat:

```bash
sqlplus system/oracle@localhost:1521:XE @sql/schema.sql
```

---

## Uruchomienie

```bash
# Zbuduj projekt (kompilacja + testy + fat-JAR)
mvn clean package

# Uruchom – domyślny zakres (ostatnie 15 lat)
java -jar target/agregator-makro-filmowy-1.0-SNAPSHOT.jar

# Uruchom z własnym zakresem lat
java -jar target/agregator-makro-filmowy-1.0-SNAPSHOT.jar --start-year 2010 --end-year 2024

# Uruchom przez Maven (bez budowania JAR)
mvn exec:java -Dexec.args="--start-year 2015 --end-year 2024"

# Uruchom tylko testy
mvn test
```

---

## Wynik działania

Plik `efekt_szminki_output.csv` zawiera gotowy zbiór danych:

```
year,country_code,inflation_rate_pct,unemployment_rate_pct,gdp_growth_rate_pct,total_box_office_usd,movies_count,top_movie_title,created_at
2019,PL,2.3400,3.3000,4.5500,9850000000.00,10,Avengers: Endgame,2024-01-01T10:00:00
2020,PL,3.4000,3.1600,-2.5000,2100000000.00,10,Bad Boys for Life,2024-01-01T10:00:00
2021,PL,5.1000,3.3600,5.9000,7200000000.00,10,Spider-Man: No Way Home,2024-01-01T10:00:00
2022,PL,14.4000,2.9000,5.3000,8900000000.00,10,Top Gun: Maverick,2024-01-01T10:00:00
```

---

## Użyte technologie

| Technologia | Rola w projekcie |
|-------------|-----------------|
| `java.net.http.HttpClient` | Asynchroniczne zapytania HTTP do API |
| `CompletableFuture` | Wielowątkowość – równoległe pobieranie danych |
| `Jackson ObjectMapper` | Parsowanie JSON → obiekty Java |
| `JDBC + ojdbc11` | Połączenie z Oracle SQL |
| `OpenCSV` | Generowanie pliku CSV |
| `SLF4J + Logback` | Logowanie do konsoli i pliku rotacyjnego |
| `JUnit 5` | Testy jednostkowe warstwy Transform |
| `Maven Shade Plugin` | Budowanie fat-JAR (uber-jar) |

---

## Etapy realizacji

| Etap | Tygodnie | Zakres |
|------|----------|--------|
| 1 – Model | 1–2 | `model/` POJO + schemat Oracle SQL |
| 2 – Extract | 3–5 | `extract/` HTTP klienty + CompletableFuture |
| 3 – Transform | 6–8 | `transform/` DataCleaner + DataMerger |
| 4 – Load | 9–10 | `load/` JDBC Batch + CsvExporter |
| 5 – Integracja | 11–12 | `Main` + CLI + JUnit 5 + README |

---

*Projekt akademicki – Programowanie Komputerów*  
*Autor: Junior Data Engineer candidate*
