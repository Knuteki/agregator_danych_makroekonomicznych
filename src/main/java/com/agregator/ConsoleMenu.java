package com.agregator;

import com.agregator.model.AgregatedRecord;
import com.agregator.model.LipstickEffect;

import java.io.PrintStream;
import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Scanner;
import java.util.Set;
import java.util.TreeSet;

public class ConsoleMenu {
    private static final String EXIT = "0";
    private static final Locale POLISH = Locale.forLanguageTag("pl-PL");

    private final Scanner in;
    private final PrintStream out;

    public ConsoleMenu(Scanner in, PrintStream out) {
        this.in = in;
        this.out = out;
    }

    public void run(List<AgregatedRecord> records) {
        Set<String> countries = new TreeSet<>();
        for (AgregatedRecord r : records) {
            countries.add(r.getCountryCode());
        }
        out.printf("%nDostepne kody: %s%n", String.join(", ", countries));

        String code;
        do {
            out.print("Podaj kod kraju (0 = koniec): ");
            out.flush();
            code = in.hasNextLine() ? in.nextLine().trim().toUpperCase(Locale.ROOT) : EXIT;
            if (countries.contains(code)) {
                printCountry(records, code);
            } else if (!code.equals(EXIT)) {
                out.printf("Brak danych dla kodu \"%s\".%n", code);
            }
        } while (!code.equals(EXIT));
    }

    private void printCountry(List<AgregatedRecord> records, String code) {
        Map<LipstickEffect, Integer> totals = new EnumMap<>(LipstickEffect.class);
        out.printf("%n%-6s %-18s %14s %14s %14s%n", "Rok", "Ocena", "Kultura %", "Konsumpcja %", "Odchyl. pp");
        for (AgregatedRecord r : records) {
            if (!r.getCountryCode().equals(code)) {
                continue;
            }
            LipstickEffect effect = r.getLipstickEffect() == null ? LipstickEffect.BRAK_DANYCH : r.getLipstickEffect();
            totals.merge(effect, 1, Integer::sum);
            out.printf("%-6d %-18s %14s %14s %14s%n", r.getYear(), effect,
                    format(r.getCultureRealGrowthPct()),
                    format(r.getConsumptionPerCapitaGrowth()),
                    format(r.getRelativeExcessPp()));
        }
        out.println();
        totals.forEach((effect, count) -> out.printf("%-18s %3d%n", effect, count));
        out.println();
    }

    private static String format(BigDecimal value) {
        return value == null ? "-" : String.format(POLISH, "%.2f", value);
    }
}
