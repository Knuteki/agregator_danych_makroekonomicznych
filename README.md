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
        AI["AiAnalyst\nClaude (Anthropic API)"]
        DASH[("dashboard_efekt_szminki.html\nwykresy + raport AI")]
        AI --> DASH
    end
```

---

## Struktura projektu

```
src/main/java/com/agregator/
├── Main.java                      # Punkt wejścia ETL
├── CliArgs.java                   # CLI (--start-year / --end-year / --countries)
├── extract/
│   ├── ApiHttpClient.java         # Wspólny HTTP: limit równoległości + ponawianie (429/5xx)
│   ├── WorldBankClient.java       # HTTP → World Bank API (inflacja, bezrobocie, PKB)
│   ├── EurostatClient.java        # Krajowe wydatki na usługi kulturalne (CP096)
│   └── TmdbClient.java            # HTTP → TMDB API (box-office filmowy)
├── transform/
│   ├── DataCleaner.java           # Deduplication, imputation, outlier removal
│   ├── LipstickAnalyzer.java      # Wskaźniki i ocena efektu szminki
│   └── DataMerger.java            # Merge makro + filmy wg klucza roku
├── analysis/
│   ├── AiAnalyst.java             # Analiza danych przez Claude (Anthropic Java SDK)
│   ├── AiReport.java              # Struktura raportu AI (werdykt, wnioski, lata)
│   └── AiAnalysis.java            # Raport + model + zużyte tokeny
├── load/
│   ├── OracleDatabaseLoader.java  # JDBC Batch UPSERT (MERGE INTO Oracle)
│   ├── CsvExporter.java           # Eksport do .csv (OpenCSV)
│   └── DashboardGenerator.java    # Dashboard HTML (jeden plik, działa offline)
└── model/
    ├── MacroIndicator.java        # POJO: dane makroekonomiczne
    ├── MovieData.java             # POJO: dane filmowe z TMDB
    └── AgregatedRecord.java       # POJO: zunifikowany rekord wyjściowy

src/test/java/com/agregator/
├── CliArgsTest.java               # argumenty CLI
├── extract/ApiClientsTest.java    # klienci API na lokalnym serwerze HTTP
├── analysis/AiAnalystTest.java    # klient AI na lokalnym serwerze HTTP (bez klucza)
├── load/DashboardGeneratorTest.java # dashboard: dane, escapowanie, brak AI
├── load/CsvExporterTest.java      # format CSV
└── transform/
    ├── DataCleanerTest.java       # czyszczenie danych
    └── DataMergerTest.java        # scalanie danych

src/main/resources/
├── config.properties              # Konfiguracja (klucz API, URL Oracle, ścieżki)
├── dashboard/template.html        # Szablon dashboardu (dane wstrzykiwane jako JSON)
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

Stare wydania JDK (np. 17.0.2 z 2022 r.) nie znają certyfikatu Eurostatu (GlobalSign Root R46).
Użyj aktualnego JDK albo wskaż nowszy magazyn certyfikatów:
`java -Djavax.net.ssl.trustStore=<nowszy JDK>/lib/security/cacerts -jar ...`

---

## Konfiguracja

### 1. Klucz TMDB API (wymagany)

Zarejestruj się na [themoviedb.org/settings/api](https://www.themoviedb.org/settings/api) i wklej klucz:

```properties
# src/main/resources/config.properties
tmdb.api.key=TWOJ_KLUCZ_API_TUTAJ
```

Zamiast w pliku klucz można podać w zmiennej środowiskowej `TMDB_API_KEY`
(hasło Oracle: `ORACLE_PASSWORD`).

### Kraje

```properties
worldbank.country.codes=PL,DE,FR,GB,US,WLD
```

Wynik zawiera jeden wiersz na rok i kraj. Wskaźniki makro są osobne dla każdego kraju,
natomiast **box-office z TMDB jest globalny**, więc w danym roku jest taki sam dla wszystkich krajów.

### 2. Baza Oracle *(opcjonalne)*

Jeśli nie masz Oracle, ustaw `skip.database=true` – pipeline wygeneruje tylko CSV:

```properties
skip.database=true
```

Jeśli masz Oracle, uruchom schemat:

```bash
sqlplus system/oracle@localhost:1521:XE @sql/schema.sql
```

Jeśli tabela już istnieje, zamiast tego uruchom raz kolejno `sql/migration_01_top_film_przychod.sql` i `sql/migration_02_efekt_szminki.sql`.

---

### 3. Analiza AI i dashboard *(opcjonalne AI)*

Po zapisie CSV program wysyła tabelę z wynikami do modelu **Claude** (`claude-opus-5-5`)
i dostaje raport: ogólny werdykt, wnioski dla każdego kraju, kluczowe lata,
ograniczenia danych i propozycje dalszej analizy. Następnie generuje
**dashboard HTML** (`dashboard_efekt_szminki.html`) – jeden plik, który otwierasz
w przeglądarce, bez internetu:

- werdykt AI i podsumowanie,
- kafelki z liczbą lat z efektem TAK / CZĘŚCIOWY / NIE,
- mapa „kraj × rok” z oceną reguł (najedź, aby zobaczyć liczby),
- wykresy dla wybranego kraju: wydatki na kulturę vs konsumpcja, PKB na osobę,
  bezrobocie, światowy box office (lata spowolnienia i pandemii zaznaczone pasami),
- wnioski AI w szczegółach i tabela z danymi.

Klucz API podajesz **tylko** jako zmienną środowiskową (nigdy w `config.properties`):

```bash
export ANTHROPIC_API_KEY=...   # albo: ant auth login
```

W IntelliJ: *Run → Edit Configurations → Environment variables* →
`ANTHROPIC_API_KEY=...` (opcja „Store as project file” odznaczona).
Bez klucza program działa normalnie – dashboard powstaje bez sekcji AI.

```properties
ai.enabled=true              # false = pomiń AI
ai.model=claude-opus-5-5
ai.effort=high               # low | medium | high | xhigh | max
dashboard.path=dashboard_efekt_szminki.html
```

Jedno uruchomienie analizy to szacunkowo 10–20 tys. tokenów wejścia i kilka–kilkanaście tysięcy wyjścia
(przy cenniku Opus 5.5: 4 $ / 20 $ za mln tokenów – zwykle poniżej 0,50 $; dokładne zużycie widać w dashboardzie). AI może się mylić:
interpretuje liczby z tabeli, które zawsze możesz sprawdzić w CSV i na wykresach.

---

## Uruchomienie

```bash
# Zbuduj projekt (kompilacja + testy + fat-JAR)
mvn clean package

# Uruchom – domyślny zakres (od 2000 do poprzedniego roku)
java -jar target/agregator-makro-filmowy-1.0-SNAPSHOT.jar

# Uruchom z własnym zakresem lat
java -jar target/agregator-makro-filmowy-1.0-SNAPSHOT.jar --start-year 2010 --end-year 2024

# Własna lista krajów (nadpisuje config.properties)
java -jar target/agregator-makro-filmowy-1.0-SNAPSHOT.jar --countries PL,CZ,SK

# Uruchom przez Maven (bez budowania JAR)
mvn exec:java -Dexec.args="--start-year 2015 --end-year 2024"

# Uruchom tylko testy
mvn test
```

---

## Wynik działania

Plik `efekt_szminki_output.csv` zawiera gotowy zbiór danych (UTF-8 z BOM; w R: `fileEncoding = "UTF-8-BOM"`).
Jeśli któregoś źródła nie uda się pobrać, program kończy się błędem i nie nadpisuje pliku.
Brakujące wartości makro są uzupełniane średnią danego kraju (ostrzeżenie w logu).

Przykład (początkowe kolumny):

```
year;country_code;inflation_rate_pct;unemployment_rate_pct;gdp_growth_rate_pct;top10_box_office_usd;movies_count;top_movie_title;top_movie_revenue_usd;...
2019;PL;2,2275;3,2670;4,5805;13405447420,00;10;Avengers: Endgame;2942661253,00;...
2020;PL;3,3745;3,1550;-2,0356;3491855473,00;10;Demon Slayer -Kimetsu no Yaiba- The Movie: Mugen Train;523542183,00;...
2021;PL;5,0550;3,2680;6,9272;7652548242,00;10;Spider-Man: No Way Home;1921426073,00;...
2022;PL;14,4295;2,8110;5,2555;10226910386,00;10;Avatar: The Way of Water;2334484620,00;...
```

- `top10_box_office_usd` – **suma** przychodów top 10 filmów roku (liczba w nazwie = `tmdb.top.n.movies`)
- `top_movie_revenue_usd` – przychód samego filmu z `top_movie_title`

### Kolumny analizy efektu szminki

| Kolumna | Znaczenie |
|---|---|
| `unemployment_change_pp` | zmiana bezrobocia r/r (pkt proc.) |
| `gdp_per_capita_growth_pct`, `consumption_per_capita_growth_pct` | realny wzrost na osobę (World Bank) |
| `population` | liczba ludności |
| `culture_spending_per_capita_eur`, `..._real_per_capita_eur2020` | krajowe wydatki na usługi kulturalne na osobę: nominalne / ceny 2020 (Eurostat CP096; brak dla US, GB) |
| `culture_real_growth_pct` | zmiana realna r/r |
| `culture_share_pct`, `culture_share_change_pp` | udział w konsumpcji i jego zmiana |
| `box_office_real_usd2010`, `box_office_real_growth_pct` | globalny box-office w USD z 2010 r. (CPI USA) |
| `pandemic_year` | TAK dla 2020–2022 (2022 = odbicie po lockdownach) |
| `economic_slowdown` | konsumpcja lub PKB na osobę < 0, albo bezrobocie ≥ +0,5 pkt proc. |
| `lipstick_basis` | `KULTURA_KRAJ` albo `BOX_OFFICE_SWIAT` (tylko WLD) |
| `lipstick_effect` | `TAK`, `CZESCIOWY` (wydatki nie wzrosły, ale zyskały względem konsumpcji), `NIE`, `BRAK_SPOWOLNIENIA`, `BRAK_DANYCH`, `PANDEMIA` |
| `imputed_fields` | pola uzupełnione średnią |

Ocena pokazuje współwystępowanie, nie przyczynę. CP096 obejmuje nie tylko kina, ale też m.in. teatry, koncerty i muzea.

- `csv.format=pl` – średnik i przecinek dziesiętny; `csv.format=standard` – przecinek i kropka
- Wczytanie formatu `pl`: pandas `read_csv(plik, sep=";", decimal=",")`, R `read.csv2(plik, fileEncoding = "UTF-8-BOM")`

---

## Użyte technologie

| Technologia | Rola w projekcie |
|-------------|-----------------|
| `java.net.http.HttpClient` | Zapytania HTTP do API |
| `CompletableFuture` | Wielowątkowość – równoległe pobieranie danych |
| `Jackson ObjectMapper` | Parsowanie JSON → obiekty Java |
| `JDBC + ojdbc11` | Połączenie z Oracle SQL |
| `OpenCSV` | Generowanie pliku CSV |
| `SLF4J + Logback` | Logowanie do konsoli i pliku rotacyjnego |
| `Anthropic Java SDK` | Analiza AI (Claude, structured outputs) |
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

