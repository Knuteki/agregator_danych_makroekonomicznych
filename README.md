# ETL Pipeline – Efekt Szminki 💄📈

> **Automatyczny procesor danych (ETL)** łączący wskaźniki makroekonomiczne  
> z danymi box-office kinowego w celu zbadania tzw. **Efektu Szminki** (*Lipstick Effect*).

---

## Gotowy dashboard (bez kluczy i bazy)

Wynik programu można obejrzeć bez uruchamiania czegokolwiek i bez żadnych kluczy: plik
[`docs/dashboard.html`](docs/dashboard.html) to dashboard wygenerowany 22.12.2026 z danych World Bank, Eurostatu i OECD.
Jest to jeden plik HTML, który działa offline. Pobierz go i otwórz w przeglądarce.

Po włączeniu GitHub Pages (Settings → Pages → branch `master`, folder `/docs`) dashboard otwiera się też bezpośrednio:
https://knuteki.github.io/agregator_danych_makroekonomicznych/dashboard.html

Ten dashboard nie zawiera danych o filmach (box office z TMDB), bo do ich pobrania potrzebny jest klucz API.
Własny, pełny dashboard powstaje po uruchomieniu programu z kluczem, patrz niżej.

---

## Hipoteza badawcza

W okresach spowolnienia gospodarczego konsumenci rezygnują z dużych zakupów,
ale częściej sięgają po drobne przyjemności (kino, kosmetyki).

Program sprawdza to, porównując wydatki na kulturę z całą konsumpcją: w latach spowolnienia liczy, o ile kultura
wypadła lepiej niż konsumpcja, i zestawia to ze **zwykłą różnicą** tego samego kraju (mediana z lat bez spowolnienia i pandemii).
Dodatkowo dashboard szacuje, jak mocno wydatki na kulturę reagują na zmianę konsumpcji (przedział ufności z losowania całych lat).

Aplikacja umożliwia analizę korelacji między:

| Dane makroekonomiczne | Dane box-office |
|-----------------------|----------------|
| Inflacja CPI (%) | Suma przychodów top-10 filmów (USD) |
| Stopa bezrobocia (%) | Tytuł #1 hit kinowy roku |
| Realny wzrost PKB (%) | Liczba uwzględnionych filmów |

**Źródła danych:** [World Bank Open Data API](https://datahelpdesk.worldbank.org/) + [TMDB API](https://developer.themoviedb.org/docs) + [Eurostat](https://ec.europa.eu/eurostat/web/main/data/database) (wydatki gospodarstw w UE) + [OECD](https://data.oecd.org/api) (wydatki gospodarstw w GB i USA)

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
        DASH[("dashboard_efekt_szminki.html\nwykresy + tabela")]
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
│   ├── EurostatClient.java        # Wydatki krajowe (UE): kultura, auta, wycieczki, kosmetyki, gastronomia
│   ├── OecdClient.java            # To samo dla GB i USA z OECD (COICOP 1999: rekreacja i kultura)
│   └── TmdbClient.java            # HTTP → TMDB API (box-office filmowy)
├── transform/
│   ├── DataCleaner.java           # Deduplication, imputation, outlier removal
│   ├── LipstickAnalyzer.java      # Wskaźniki i ocena efektu szminki
│   ├── WorldAggregator.java       # Agregat SWIAT: średnia ważona z krajów z danymi
│   ├── EventCatalog.java          # Lista wojen i kryzysów z events.csv
│   └── DataMerger.java            # Merge makro + filmy wg klucza roku
├── load/
│   ├── OracleDatabaseLoader.java  # JDBC Batch UPSERT (MERGE INTO Oracle)
│   ├── CsvExporter.java           # Eksport do .csv (OpenCSV)
│   └── DashboardGenerator.java    # Dashboard HTML (jeden plik, działa offline)
└── model/
    ├── MacroIndicator.java        # POJO: dane makroekonomiczne
    ├── MovieData.java             # POJO: dane filmowe z TMDB
    ├── HouseholdSpending.java     # Wydatki gospodarstw (Eurostat, OECD)
    ├── SpendingCategory.java      # Kategorie porównywane z kulturą
    ├── LipstickEffect.java        # Możliwe oceny
    ├── EconomicEvent.java         # Wydarzenie i jego rodzaj (EventType.java)
    └── AgregatedRecord.java       # POJO: zunifikowany rekord wyjściowy

src/test/java/com/agregator/
├── CliArgsTest.java               # argumenty CLI
├── extract/ApiClientsTest.java    # klienci API na lokalnym serwerze HTTP
├── load/DashboardGeneratorTest.java # dashboard: dane i escapowanie
├── load/CsvExporterTest.java      # format CSV
└── transform/
    ├── DataCleanerTest.java       # czyszczenie danych
    ├── LipstickAnalyzerTest.java  # reguły oceny efektu szminki
    └── DataMergerTest.java        # scalanie danych

src/main/resources/
├── config.properties              # Konfiguracja (klucz API, URL Oracle, ścieżki)
├── events.csv                     # Wojny i kryzysy (lata, rodzaj, kraje)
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
worldbank.country.codes=AT,BE,BG,CY,CZ,DE,DK,EE,ES,FI,FR,GR,HR,HU,IE,IT,LT,LU,LV,MT,NL,PL,PT,RO,SE,SI,SK,GB,US,WLD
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

Jeśli tabela już istnieje, zamiast tego uruchom raz kolejno `sql/migration_01_top_film_przychod.sql`, `sql/migration_02_efekt_szminki.sql`, `sql/migration_03_trend.sql`, `sql/migration_04_wydarzenia.sql` i `sql/migration_05_swiat.sql`.

---

### 3. Dashboard

Po zapisie CSV program generuje **dashboard HTML** (`dashboard_efekt_szminki.html`) – jeden plik,
który otwierasz w przeglądarce, bez internetu:

- ocena ogólna liczona z danych: czy widać efekt, cztery sprawdziany (w tym reakcja kultury na konsumpcję z przedziałem 95%), możliwe wyjaśnienia i sposób obliczenia,
- kafelki z liczbą lat z efektem TAK / CZĘŚCIOWY / NIE,
- mapa „kraj × rok” z oceną reguł (najedź, aby zobaczyć liczby),
- tabela lat spowolnienia według wojen i kryzysów,
- małe przyjemności vs duże zakupy w latach spowolnienia (wybrany kraj i wszystkie),
- wykresy dla wybranego kraju: odchylenia od zwykłego tempa, wydatki na kulturę vs konsumpcja, PKB na osobę,
  bezrobocie, światowy box office (lata spowolnienia i pandemii zaznaczone pasami; lata 2020–2022 narysowane linią przerywaną, bo nie liczą się do oceny),
- tabela z danymi.

```properties
dashboard.path=dashboard_efekt_szminki.html   # pusta wartość = nie generuj
```

---

## Uruchomienie

```bash
# Zbuduj projekt (kompilacja + testy + fat-JAR)
mvn clean package

# Uruchom – domyślny zakres (od 1995 do poprzedniego roku)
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

Po zapisaniu wyników program pyta w konsoli o kod kraju i wypisuje tabelę ocen dla tego kraju. Wpisanie `0` kończy
działanie (tak samo brak danych na wejściu).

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
| `culture_spending_per_capita_eur`, `..._real_per_capita_eur2020` | krajowe wydatki na usługi kulturalne na osobę: nominalne / ceny 2020 (UE: Eurostat CP096; dla GB i US te kolumny są puste, bo OECD podaje kwoty w funtach i dolarach, ale wzrost i udział są liczone) |
| `culture_real_growth_pct` | zmiana realna r/r |
| `culture_share_pct`, `culture_share_change_pp` | udział w konsumpcji i jego zmiana |
| `box_office_real_usd2010`, `box_office_real_growth_pct` | globalny box-office w USD z 2010 r. (CPI USA) |
| `pandemic_year` | TAK dla 2020–2022 (2022 = odbicie po lockdownach) |
| `economic_slowdown` | konsumpcja na osobę < 0, albo PKB na osobę < 0 razem z bezrobociem ≥ +0,5 pkt proc. (sam wzrost bezrobocia lub sam spadek PKB nie wystarcza) |
| `lipstick_basis` | `KULTURA_KRAJ` (UE), `REKREACJA_OECD` (GB, US), `BOX_OFFICE_SWIAT` (WLD) albo `SUMA_KRAJOW` (SWIAT) |
| `world_coverage_pct` | tylko dla `SWIAT`: jaki udział światowej konsumpcji prywatnej mają kraje wliczone do agregatu |
| `lipstick_effect` | `TAK`, `CZESCIOWY`, `NIE`, `BRAK_SPOWOLNIENIA`, `BRAK_DANYCH`, `PANDEMIA`, `WOJNA` (reguła poniżej) |
| `event_type`, `event_name` | wojna lub kryzys w danym roku (z `events.csv`) |
| `assessed_growth_pct`, `usual_growth_pct` | oceniany wzrost wydatków na osobę i zwykłe tempo w tym kraju |
| `excess_growth_pp` | różnica: oceniany wzrost minus zwykłe tempo |
| `relative_excess_pp` | o ile przewaga nad wzrostem całej konsumpcji była większa niż zwykle (podstawa oceny) |
| `small_pleasures_excess_pp` | średnie odchylenie: kultura, kosmetyki i higiena (CP131), gastronomia (CP111) |
| `big_purchases_excess_pp` | średnie odchylenie: samochody (CP071), wycieczki zorganizowane (CP098) |
| `cars_growth_pct`, `holidays_growth_pct`, `personal_care_growth_pct`, `restaurants_growth_pct` | realna zmiana r/r na osobę |
| `imputed_fields` | pola uzupełnione średnią |

**Reguła oceny** (tylko lata spowolnienia):

- `TAK` – wydatki na kulturę (dla WLD: box office) realnie wzrosły **i** ich przewaga nad całą konsumpcją była większa niż zwykle (`relative_excess_pp` > 0),
- `CZESCIOWY` – przewaga jak wyżej, ale wydatki na kulturę nie wzrosły (spadły mniej niż konsumpcja),
- `NIE` – w pozostałych przypadkach,
- `BRAK_DANYCH` – m.in. gdy kraj ma mniej niż 5 lat zwykłych z danymi.

**Wiersz `SWIAT`** to średnia ważona wzrostów z krajów, które mają dane o wydatkach (UE, GB, USA), z wagami wydatków
prywatnych w USD z poprzedniego roku (World Bank, `NE.CON.PRVT.CD`), w latach z danymi z co najmniej 5 krajów
i z pokryciem co najmniej 30% światowej konsumpcji prywatnej. Konsumpcję, PKB, bezrobocie i kategorie wydatków
agreguje się tak samo, a spowolnienie i ocenę liczy się jak dla kraju. Nie obejmuje m.in. Chin, Indii i Brazylii,
więc nie jest miarą całego świata. Wiersze `WLD` (box office) i `SWIAT` nie wchodzą do zbiorczych liczb w dashboardzie.

**Wojny i kryzysy** są wpisane w `src/main/resources/events.csv` (daty przybliżone, można je edytować;
po zmianie trzeba przebudować JAR). `WOJNA_W_KRAJU` wyłącza rok z oceny i ze zwykłego tempa,
pozostałe rodzaje tylko oznaczają lata.

Dla GB i USA (`lipstick_basis` = `REKREACJA_OECD`) wydatki na kulturę to „usługi rekreacyjne i kulturalne” z OECD (COICOP 1999, kod CP094): zakres jest szerszy niż CP096 w UE i obejmuje m.in. sport i hazard, więc wyników nie należy porównywać wprost. Dla GB brak wycieczek zorganizowanych (OECD nie podaje dla nich wolumenu). Zapytanie do OECD wykonuje się raz na uruchomienie programu (API ma niski limit zapytań).

Duże zakupy łatwiej odłożyć niż drobne, więc to, że spadają mocniej, samo nie dowodzi efektu szminki.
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

