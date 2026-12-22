# Schemat działania agregatora danych

Kształty: owal – początek i koniec, prostokąt – czynność programu,
równoległobok – pobieranie lub zapisywanie danych, romb – decyzja.
Czarne owale oznaczają zakończenie z błędem.

```mermaid
flowchart TD
    START(["START:<br>Uruchomienie programu"])
    CFG[/"Wczytanie ustawień z pliku config.properties<br>oraz klucza TMDB i hasła do bazy<br>z ustawień komputera"/]
    CLI[/"Odczytanie opcji podanych przy uruchomieniu:<br>zakres lat i lista krajów"/]
    OKCFG{"Czy ustawienia<br>są poprawne?"}
    ERRCFG[/"Zapisz informację<br>o błędnych ustawieniach"/]
    ENDCFG(["KONIEC:<br>Błędne ustawienia"])
    PREP["Przygotowanie listy lat<br>(dodatkowo rok wcześniej,<br>potrzebny do porównań)"]

    WB[/"Pobranie danych gospodarczych<br>z Banku Światowego: inflacja,<br>bezrobocie, PKB, wydatki ludzi,<br>liczba mieszkańców"/]
    CPI[/"Pobranie wskaźnika<br>cen w USA z Banku<br>Światowego"/]
    TM1[/"Pobranie listy 10 filmów<br>z największym przychodem<br>w każdym roku z bazy TMDB"/]
    WWB["Czekanie na<br>odpowiedź serwera"]
    WCPI["Czekanie na<br>odpowiedź serwera"]
    TM2[/"Pobranie szczegółów<br>każdego filmu: tytuł<br>i przychód w USD"/]
    WTM["Czekanie na<br>odpowiedź serwera"]
    CODES["Odczytanie kodów krajów<br>z odpowiedzi Banku Światowego"]
    EU[/"Pobranie z Eurostatu (UE) i OECD (GB, USA)<br>wydatków ludzi: kultura, kosmetyki,<br>gastronomia, samochody, wycieczki"/]
    WEU["Czekanie na<br>odpowiedź serwera"]

    ALL["Oczekiwanie na komplet<br>danych ze wszystkich źródeł<br>(nieudane zapytanie program<br>ponawia, maksymalnie 6 razy)"]
    OKDATA{"Czy udało się<br>pobrać wszystkie<br>dane?"}
    ERRDATA[/"Zapisz informację o błędzie<br>(poprzedni plik CSV<br>zostaje bez zmian)"/]
    ENDDATA(["KONIEC:<br>Błąd pobierania danych"])

    CLEAN1["Porządkowanie danych gospodarczych:<br>usunięcie powtórzeń i wartości<br>nierealnych (inflacja ponad 1000%)"]
    FILL["Uzupełnienie brakujących wartości<br>średnią z danego kraju<br>i oznaczenie, które pola uzupełniono"]
    CLEAN2["Porządkowanie danych o filmach:<br>usunięcie powtórzeń oraz filmów<br>bez przychodu lub bez tytułu"]
    MERGE["Połączenie danych gospodarczych<br>i filmowych według roku: suma przychodów<br>10 filmów, najlepszy film i jego przychód"]
    CULT["Obliczenie wydatków<br>na jednego mieszkańca i części<br>kultury we wszystkich wydatkach"]
    REAL["Przeliczenie przychodów filmów<br>na ceny z 2010 roku<br>(bez wpływu wzrostu cen w USA)"]
    DIFF["Obliczenie zmian względem<br>poprzedniego roku i zwykłej różnicy<br>wobec konsumpcji w każdym kraju"]

    TAG["Oznaczenie lat<br>kryzysów i wojen<br>(plik events.csv)"]
    NEXT["Wybranie kolejnego<br>kraju i roku do oceny"]
    WARQ{"Czy w tym roku w kraju<br>trwała wojna?"}
    R_WAR["Wynik:<br>WOJNA"]
    PAN{"Czy to rok pandemii<br>2020–2022?"}
    SLOW{"Czy było spowolnienie gospodarki?<br>(spadek wydatków ludzi na mieszkańca<br>albo spadek PKB na mieszkańca razem<br>ze wzrostem bezrobocia o co najmniej 0,5 punktu)"}
    UP{"Czy wydatki na kulturę<br>wzrosły i wypadły lepiej niż cała<br>konsumpcja, ponad zwykłą różnicę?<br>(dla całego świata:<br>przychody kin)"}
    SHARE{"Czy na tle wszystkich<br>wydatków kultura wypadła<br>lepiej niż zwykle?"}
    R_PAN["Wynik:<br>PANDEMIA"]
    R_NOSLOW["Wynik:<br>BRAK_SPOWOLNIENIA"]
    R_NODATA["Wynik:<br>BRAK_DANYCH"]
    R_TAK["Wynik: TAK<br>(efekt szminki)"]
    R_CZESC["Wynik:<br>CZESCIOWY"]
    R_NIE["Wynik:<br>NIE"]
    MORE{"Czy ocenione są<br>wszystkie kraje i lata?"}

    DROP["Usunięcie dodatkowego roku<br>użytego tylko do porównań"]
    ANY{"Czy są dane<br>do zapisania?"}
    WARN[/"Zapisz ostrzeżenie<br>o braku danych"/]
    ENDEMPTY(["KONIEC:<br>Brak danych"])

    DBQ{"Czy zapisywać do bazy?<br>(ustawienie skip.database)"}
    DBCON[/"Połączenie z bazą<br>danych Oracle SQL"/]
    DBSAVE[/"Zbiorczy zapis danych do tabeli:<br>nowe wiersze są dodawane,<br>istniejące aktualizowane"/]
    DBOK{"Czy zapis do bazy<br>się udał?"}
    DBUNDO["Cofnięcie zmian w bazie<br>i zapamiętanie błędu"]
    CSV[/"Zapis wyników do pliku CSV<br>(najpierw do pliku tymczasowego,<br>potem zamiana starego pliku)"/]
    DASH[/"Utworzenie dashboardu HTML:<br>wykresy<br>i tabela z danymi"/]
    SAVEOK{"Czy wystąpił<br>błąd zapisu?"}
    ENDSAVE(["KONIEC:<br>Błąd zapisu"])
    SUM[/"Wyświetlenie podsumowania<br>i lat z oceną efektu szminki"/]
    ENDOK(["KONIEC:<br>Sukces"])

    START --> CFG --> CLI --> OKCFG
    OKCFG -- Nie --> ERRCFG --> ENDCFG
    OKCFG -- Tak --> PREP
    PREP --> WB & CPI & TM1
    WB --> WWB --> CODES --> EU --> WEU --> ALL
    CPI --> WCPI --> ALL
    TM1 --> TM2 --> WTM --> ALL
    ALL --> OKDATA
    OKDATA -- Nie --> ERRDATA --> ENDDATA
    OKDATA -- Tak --> CLEAN1 --> FILL --> CLEAN2 --> MERGE --> CULT --> REAL --> DIFF --> TAG --> NEXT --> WARQ
    WARQ -- Tak --> R_WAR
    WARQ -- Nie --> PAN
    PAN -- Tak --> R_PAN
    PAN -- Nie --> SLOW
    SLOW -- Nie --> R_NOSLOW
    SLOW -- Brak danych --> R_NODATA
    SLOW -- Tak --> UP
    UP -- Tak --> R_TAK
    UP -- Brak danych --> R_NODATA
    UP -- Nie --> SHARE
    SHARE -- Tak --> R_CZESC
    SHARE -- Nie --> R_NIE
    SHARE -- Brak danych --> R_NODATA
    R_WAR & R_PAN & R_NOSLOW & R_NODATA & R_TAK & R_CZESC & R_NIE --> MORE
    MORE -- Nie --> NEXT
    MORE -- Tak --> DROP --> ANY
    ANY -- Nie --> WARN --> ENDEMPTY
    ANY -- Tak --> DBQ
    DBQ -- Tak --> DBCON --> DBSAVE --> DBOK
    DBOK -- Nie --> DBUNDO --> CSV
    DBOK -- Tak --> CSV
    DBQ -- Nie --> CSV
    CSV --> DASH
    DASH --> SAVEOK
    SAVEOK -- Tak --> ENDSAVE
    SAVEOK -- Nie --> SUM --> ENDOK

    classDef term fill:#ffffff,stroke:#1f2937,stroke-width:2px,color:#111827
    classDef termErr fill:#000000,stroke:#9ca3af,stroke-width:2px,color:#ffffff
    classDef box fill:#ffffff,stroke:#1f2937,stroke-width:1px,color:#111827
    class START,ENDOK term
    class ENDCFG,ENDDATA,ENDEMPTY,ENDSAVE termErr
    class CFG,CLI,ERRCFG,PREP,WB,CPI,TM1,WWB,WCPI,TM2,WTM,CODES,EU,WEU,ALL,ERRDATA,CLEAN1,FILL,CLEAN2,MERGE,CULT,REAL,DIFF,TAG,NEXT,R_WAR,R_PAN,R_NOSLOW,R_NODATA,R_TAK,R_CZESC,R_NIE,DROP,WARN,DBCON,DBSAVE,DBUNDO,CSV,DASH,SUM box
    class OKCFG,OKDATA,WARQ,PAN,SLOW,UP,SHARE,MORE,ANY,DBQ,DBOK,SAVEOK box
```
