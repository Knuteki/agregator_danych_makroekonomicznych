package com.agregator.load;

import com.agregator.model.AgregatedRecord;
import com.agregator.model.LipstickEffect;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class DashboardGeneratorTest {

    @TempDir
    Path dir;

    private static AgregatedRecord record() {
        AgregatedRecord r = new AgregatedRecord(2009, "PL", null, new BigDecimal("8.2"), null,
                new BigDecimal("6000000000"), 10, "Film </script><script>alert(1)</script>");
        r.setCultureRealGrowthPct(new BigDecimal("4.1"));
        r.setLipstickEffect(LipstickEffect.TAK);
        r.setEconomicSlowdown(true);
        r.setImputedFields(new java.util.TreeSet<>(Set.of("inflation")));
        return r;
    }

    private static JsonNode embeddedData(String html) throws Exception {
        String start = "id=\"dashboard-data\">";
        int a = html.indexOf(start) + start.length();
        int b = html.indexOf("</script>", a);
        return new ObjectMapper().readTree(html.substring(a, b));
    }

    @Test
    void writesSelfContainedHtmlWithEscapedData() throws Exception {
        Path out = dir.resolve("sub/dash.html");
        new DashboardGenerator().generate(out, List.of(record()));

        String html = Files.readString(out);
        assertFalse(html.contains("__DATA__"));
        assertFalse(html.contains("</script><script>alert"), "dane nie moga zamknac znacznika <script>");
        assertFalse(html.contains("https://"), "dashboard dziala offline – bez zewnetrznych zasobow");
        JsonNode data = embeddedData(html);
        JsonNode rec = data.get("records").get(0);
        assertEquals("TAK", rec.get("effect").asText());
        assertEquals(4.1, rec.get("cultureGrowth").asDouble());
        assertTrue(rec.get("inflation").isNull());
        assertEquals("inflation", rec.get("imputed").get(0).asText());
        assertEquals("Film </script><script>alert(1)</script>", rec.get("topMovie").asText());
        assertFalse(Files.exists(dir.resolve("sub/dash.html.tmp")));
    }
}
