package com.agregator;

import com.agregator.model.AgregatedRecord;
import com.agregator.model.LipstickEffect;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Scanner;

import static org.junit.jupiter.api.Assertions.*;

class ConsoleMenuTest {

    private static String run(String input) {
        AgregatedRecord r = new AgregatedRecord(2009, "PL", null, null, null, null, null, null);
        r.setLipstickEffect(LipstickEffect.TAK);
        r.setCultureRealGrowthPct(new BigDecimal("4.125"));
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        PrintStream out = new PrintStream(bytes, true, StandardCharsets.UTF_8);
        new ConsoleMenu(new Scanner(input), out).run(List.of(r));
        return bytes.toString(StandardCharsets.UTF_8);
    }

    @Test
    void showsFormattedRowsForTypedCountryUntilZero() {
        String text = run(" pl \nxx\n0\npl\n");
        assertTrue(text.contains("2009   TAK"), text);
        assertTrue(text.contains("4,13"), text);
        assertTrue(text.contains("Brak danych dla kodu \"XX\""), text);
        assertEquals(3, text.split("Podaj kod kraju", -1).length - 1, "po 0 nie pyta dalej");
    }

    @Test
    void endsWhenThereIsNoInput() {
        String text = run("");
        assertEquals(1, text.split("Podaj kod kraju", -1).length - 1);
    }
}
