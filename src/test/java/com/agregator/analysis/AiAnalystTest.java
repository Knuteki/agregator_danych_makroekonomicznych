package com.agregator.analysis;

import com.agregator.model.AgregatedRecord;
import com.agregator.model.LipstickEffect;
import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/** Testy klienta AI na lokalnym serwerze HTTP – bez sieci i bez prawdziwego klucza. */
class AiAnalystTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String KEY = "test-key-123";

    private HttpServer server;
    private final AtomicReference<String> requestBody = new AtomicReference<>();
    private final AtomicReference<String> betaHeader = new AtomicReference<>();
    private final AtomicReference<String> keyHeader = new AtomicReference<>();
    private volatile int status = 200;
    private volatile String responseBody = "";

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/messages", ex -> {
            requestBody.set(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            betaHeader.set(ex.getRequestHeaders().getFirst("anthropic-beta"));
            String auth = ex.getRequestHeaders().getFirst("Authorization");
            keyHeader.set(auth != null ? auth.replaceFirst("^Bearer ", "")
                    : ex.getRequestHeaders().getFirst("x-api-key"));
            byte[] out = responseBody.getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(status, out.length);
            ex.getResponseBody().write(out);
            ex.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private AiAnalyst analyst() {
        AnthropicClient client = AnthropicOkHttpClient.builder()
                .baseUrl("http://127.0.0.1:" + server.getAddress().getPort())
                .apiKey(KEY)
                .maxRetries(0)
                .build();
        return new AiAnalyst(client, null, "high", 16_000L);
    }

    private static List<AgregatedRecord> records() {
        AgregatedRecord r = new AgregatedRecord(2009, "PL", new BigDecimal("3.8"), new BigDecimal("8.2"),
                new BigDecimal("2.8"), new BigDecimal("6000000000"), 10, "Avatar\tfilm");
        r.setConsumptionPerCapitaGrowth(new BigDecimal("-0.5"));
        r.setCultureRealGrowthPct(new BigDecimal("4.10"));
        r.setEconomicSlowdown(true);
        r.setPandemicYear(false);
        r.setLipstickEffect(LipstickEffect.TAK);
        r.setLipstickBasis("KULTURA_KRAJ");
        return List.of(r);
    }

    private static String message(String stopReason, String text) throws IOException {
        ObjectNode m = JSON.createObjectNode();
        m.put("id", "msg_test");
        m.put("type", "message");
        m.put("role", "assistant");
        m.put("model", "claude-opus-5-5");
        m.putNull("container");
        m.putNull("context_management");
        m.put("stop_reason", stopReason);
        m.putNull("stop_sequence");
        ObjectNode block = m.putArray("content").addObject();
        block.put("type", "text");
        block.put("text", text);
        block.putNull("citations");
        ObjectNode usage = m.putObject("usage");
        usage.put("input_tokens", 1200);
        usage.put("output_tokens", 800);
        return JSON.writeValueAsString(m);
    }

    private static String reportJson() throws IOException {
        AiReport report = new AiReport("Efekt szminki widac w 2009 r.", "CZESCIOWO_POTWIERDZONY", "SREDNI",
                "Akapit 1.\n\nAkapit 2.",
                List.of(new AiReport.CountryInsight("PL", "POTWIERDZONY", "Kultura +4,1% przy spadku konsumpcji.")),
                List.of(new AiReport.KeyYear(2009, "PL", "Kryzys", "Wydatki na kulture rosly.")),
                List.of("Malo lat spowolnienia."), List.of("Dodac dane o frekwencji."));
        return JSON.writeValueAsString(report);
    }

    @Test
    void returnsStructuredReportAndSendsExpectedRequest() throws Exception {
        responseBody = message("end_turn", reportJson());

        AiAnalysis result;
        try (AiAnalyst a = analyst()) {
            result = a.analyze(records());
        }

        assertEquals("CZESCIOWO_POTWIERDZONY", result.report().verdict());
        assertEquals("PL", result.report().countries().get(0).countryCode());
        assertEquals(2009, result.report().keyYears().get(0).year());
        assertEquals(1200, result.inputTokens());
        assertEquals("claude-opus-5-5", result.model());

        assertEquals(KEY, keyHeader.get());
        assertTrue(betaHeader.get().contains("server-side-fallback-2026-07-01"), betaHeader.get());
        JsonNode body = JSON.readTree(requestBody.get());
        assertEquals("claude-opus-5-5", body.get("model").asText());
        assertEquals("default", body.get("fallbacks").asText());
        assertEquals("high", body.at("/output_config/effort").asText());
        assertEquals("json_schema", body.at("/output_config/format/type").asText());
        String prompt = body.at("/messages/0/content").toString();
        assertTrue(prompt.contains("2009\\tPL"), "tabela z danymi trafia do promptu");
        assertTrue(prompt.contains("Avatar film"), "tabulator w tytule nie psuje TSV");
    }

    @Test
    void refusalIsReportedAsError() throws Exception {
        responseBody = message("refusal", "");
        try (AiAnalyst a = analyst()) {
            var e = assertThrows(AiAnalyst.AiAnalysisException.class, () -> a.analyze(records()));
            assertTrue(e.getMessage().contains("odmowil"));
        }
    }

    @Test
    void truncatedResponseIsReportedAsError() throws Exception {
        responseBody = message("max_tokens", "{\"headline\": \"cut");
        try (AiAnalyst a = analyst()) {
            var e = assertThrows(AiAnalyst.AiAnalysisException.class, () -> a.analyze(records()));
            assertTrue(e.getMessage().contains("max_tokens"));
        }
    }

    @Test
    void authErrorDoesNotLeakKey() throws Exception {
        status = 401;
        responseBody = "{\"type\":\"error\",\"error\":{\"type\":\"authentication_error\",\"message\":\"invalid x-api-key\"}}";
        try (AiAnalyst a = analyst()) {
            var e = assertThrows(AiAnalyst.AiAnalysisException.class, () -> a.analyze(records()));
            assertFalse(e.getMessage().contains(KEY));
        }
    }
}
