package com.agregator.extract;

import com.agregator.model.MacroIndicator;
import com.agregator.model.MovieData;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

class ApiClientsTest {
    private record Reply(int status, String body) {}

    private HttpServer server;
    private ExecutorService pool;
    private String url;
    private final AtomicInteger active = new AtomicInteger();
    private final AtomicInteger maxActive = new AtomicInteger();
    private final AtomicInteger total = new AtomicInteger();
    private volatile Function<String, Reply> handler;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        pool = Executors.newCachedThreadPool();
        server.setExecutor(pool);
        server.createContext("/", ex -> {
            total.incrementAndGet();
            maxActive.accumulateAndGet(active.incrementAndGet(), Math::max);
            try {
                Thread.sleep(5);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            Reply r = handler.apply(ex.getRequestURI().toString());
            byte[] body = r.body().getBytes(StandardCharsets.UTF_8);
            active.decrementAndGet();
            ex.sendResponseHeaders(r.status(), body.length);
            ex.getResponseBody().write(body);
            ex.close();
        });
        server.start();
        url = "http://localhost:" + server.getAddress().getPort();
    }

    @AfterEach
    void stop() {
        server.stop(0);
        pool.shutdownNow();
    }

    private List<MovieData> movies(int topN, List<Integer> years) {
        try (TmdbClient c = new TmdbClient(url, "key", topN, new ApiHttpClient(4, 1))) {
            return c.fetchMoviesForYearsAsync(years).join();
        }
    }

    private static Reply discover(String uri) {
        int year = Integer.parseInt(uri.replaceAll(".*primary_release_year=(\\d+).*", "$1"));
        int page = Integer.parseInt(uri.replaceAll(".*[&]page=(\\d+).*", "$1"));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 20; i++) {
            sb.append(i > 0 ? "," : "").append("{\"id\":").append(year * 100 + (page - 1) * 20 + i).append('}');
        }
        return new Reply(200, "{\"results\":[" + sb + "]}");
    }

    private static Reply details(String uri) {
        String id = uri.replaceAll(".*/movie/(\\d+).*", "$1");
        return new Reply(200, "{\"id\":" + id + ",\"title\":\"F" + id + "\",\"revenue\":10}");
    }

    private static Reply tmdb(String uri) {
        return uri.startsWith("/discover") ? discover(uri) : details(uri);
    }

    @Test
    void losesNoMoviesWhenRateLimited() {
        Map<String, Boolean> seen = new ConcurrentHashMap<>();
        handler = uri -> seen.put(uri, true) == null ? new Reply(429, "") : tmdb(uri);

        assertEquals(150, movies(10, java.util.stream.IntStream.range(2005, 2020).boxed().toList()).size());
        assertTrue(maxActive.get() <= 4, "rownoleglych zapytan: " + maxActive.get());
    }

    @Test
    void fetchesMoreThanOnePage() {
        handler = ApiClientsTest::tmdb;
        assertEquals(50, movies(50, List.of(2020)).size());
    }

    @Test
    void invalidKeyFailsWithoutRetry() {
        handler = uri -> new Reply(401, "{}");
        CompletionException e = assertThrows(CompletionException.class, () -> movies(10, List.of(2020)));
        assertTrue(e.getCause().getMessage().contains("HTTP 401"));
        assertFalse(e.getCause().getMessage().contains("key"), "klucz API nie moze wyciec");
        assertEquals(1, total.get());
    }

    @Test
    void skipsMissingMovieButFailsOnPersistentServerError() {
        handler = uri -> uri.contains("/movie/202003") ? new Reply(404, "{}") : tmdb(uri);
        assertEquals(9, movies(10, List.of(2020)).size());

        handler = uri -> uri.contains("/movie/202003") ? new Reply(503, "{}") : tmdb(uri);
        assertThrows(CompletionException.class, () -> movies(10, List.of(2020)));
    }

    private List<MacroIndicator> macro(String... countries) {
        try (WorldBankClient c = new WorldBankClient(url, List.of(countries), 2005, 2006,
                new ApiHttpClient(3, 1))) {
            return c.fetchAllIndicatorsAsync().join();
        }
    }

    @Test
    void readsCountryCodeFromResponse() {
        handler = uri -> {
            assertTrue(uri.contains("/country/POL;US/") && uri.contains("date=2005:2006"), uri);
            String v = uri.contains("CPI") ? "1.5" : uri.contains("UEM") ? "2.5" : "null";
            return new Reply(200, "[{},[" +
                    "{\"country\":{\"id\":\"US\"},\"countryiso3code\":\"USA\",\"date\":\"2005\",\"value\":" + v + "}," +
                    "{\"country\":{\"id\":\"PL\"},\"countryiso3code\":\"POL\",\"date\":\"2005\",\"value\":" + v + "}]]");
        };
        List<MacroIndicator> result = macro("POL", "US");

        assertEquals(List.of("PL", "US"), result.stream().map(MacroIndicator::getCountryCode).toList());
        assertEquals(1.5, result.get(1).getInflationRate().doubleValue());
        assertEquals(2.5, result.get(1).getUnemploymentRate().doubleValue());
        assertNull(result.get(1).getGdpGrowthRate());
    }

    @Test
    void invalidCountryGivesNoRecords() {
        handler = uri -> new Reply(200, "[{\"message\":[{\"id\":\"120\",\"value\":\"not valid\"}]}]");
        assertTrue(macro("XX").isEmpty());
    }

    @Test
    void parsesEurostatJsonStat() {
        handler = uri -> {
            assertTrue(uri.contains("geo=EL") && !uri.contains("WLD"), uri);
            return new Reply(200, "{\"value\":{\"0\":1,\"1\":2,\"2\":10,\"3\":20,\"4\":5,\"6\":7}," +
                    "\"id\":[\"freq\",\"unit\",\"coicop18\",\"geo\",\"time\"],\"size\":[1,2,2,1,2],\"dimension\":{" +
                    dim("freq", "A") + "," + dim("unit", "CP_MEUR", "CLV20_MEUR") + "," +
                    dim("coicop18", "CP096", "TOTAL") + "," + dim("geo", "EL") + "," +
                    dim("time", "2008", "2009") + "}}");
        };
        try (EurostatClient c = new EurostatClient(url, new ApiHttpClient(1, 1))) {
            var r = c.fetchAsync(List.of("GR", "WLD"), 2008, 2009).join();
            assertEquals(2, r.size());
            assertEquals("GR", r.get(1).countryCode());
            assertEquals(2, r.get(1).nominal().intValue());
            assertEquals(20, r.get(1).totalNominal().intValue());
            assertEquals(5, r.get(0).real().intValue());
            assertNull(r.get(1).real());
        }
    }

    private static final String OECD_HEADER =
            "DATAFLOW,REF_AREA,EXPENDITURE,UNIT_MEASURE,PRICE_BASE,TIME_PERIOD,OBS_VALUE,UNIT_MULT,CURRENCY\n";

    @Test
    void parsesOecdCsvForBritainAndUnitedStates() {
        handler = uri -> {
            assertTrue(uri.contains("A.GBR+USA.S14") && uri.contains("DF_TABLE5_T501") && uri.contains("format=csvfile"), uri);
            return new Reply(200, OECD_HEADER
                    + "X,GBR,CP094,XDC,V,2008,100,6,GBP\n"
                    + "X,GBR,CP094,XDC,LR,2008,90,6,_Z\n"
                    + "X,GBR,_T,XDC,V,2008,1000,6,GBP\n"
                    + "X,GBR,CP071,XDC,LR,2008,50,6,_Z\n"
                    + "X,USA,CP094,XDC,V,2009,2,9,USD\n"
                    + "X,USA,CP094,XDC,LR,2009,,6,_Z\n");
        };
        try (OecdClient c = new OecdClient(url, new ApiHttpClient(1, 1))) {
            var r = c.fetchAsync(List.of("GB", "US", "PL"), 2008, 2009).join();
            assertEquals(2, r.size());
            var gb = r.get(0);
            assertEquals("GB", gb.countryCode());
            assertEquals(2008, gb.year());
            assertEquals(100, gb.nominal().intValue());
            assertEquals(90, gb.real().intValue());
            assertEquals(1000, gb.totalNominal().intValue());
            assertEquals(50, gb.otherReal().get(com.agregator.model.SpendingCategory.CARS).intValue());
            assertEquals("GBP", gb.currency());
            assertTrue(gb.fromOecd() && !gb.inEuro());
            assertEquals(2000, r.get(1).nominal().intValue(), "mnoznik 10^9 przeliczony na miliony");
            assertNull(r.get(1).real());
        }
    }

    @Test
    void oecdWithoutCoveredCountriesMakesNoRequest() {
        handler = uri -> new Reply(500, "nie powinno byc wywolane");
        try (OecdClient c = new OecdClient(url, new ApiHttpClient(1, 1))) {
            assertTrue(c.fetchAsync(List.of("PL", "DE"), 2008, 2009).join().isEmpty());
            assertEquals(0, total.get());
        }
    }

    @Test
    void oecdNoRecordsIsEmptyButServerErrorFails() {
        handler = uri -> new Reply(404, "NoRecordsFound");
        try (OecdClient c = new OecdClient(url, new ApiHttpClient(1, 1))) {
            assertTrue(c.fetchAsync(List.of("GB"), 2008, 2009).join().isEmpty());
        }
        handler = uri -> new Reply(400, "zle zapytanie");
        try (OecdClient c = new OecdClient(url, new ApiHttpClient(1, 1))) {
            assertThrows(CompletionException.class, () -> c.fetchAsync(List.of("GB"), 2008, 2009).join());
        }
    }

    private static String dim(String name, String... codes) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < codes.length; i++) {
            sb.append(i > 0 ? "," : "").append('"').append(codes[i]).append("\":").append(i);
        }
        return "\"" + name + "\":{\"category\":{\"index\":{" + sb + "}}}";
    }
}
