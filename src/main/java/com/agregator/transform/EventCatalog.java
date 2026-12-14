package com.agregator.transform;

import com.agregator.model.EconomicEvent;
import com.agregator.model.EventType;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

/** Wczytuje liste wydarzen z zasobu events.csv. */
public final class EventCatalog {

    private static final String RESOURCE = "/events.csv";

    private EventCatalog() {}

    public static List<EconomicEvent> load() {
        try (InputStream in = EventCatalog.class.getResourceAsStream(RESOURCE)) {
            if (in == null) throw new IllegalStateException("Brak zasobu " + RESOURCE);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).lines()
                    .filter(line -> !line.isBlank() && !line.startsWith("#"))
                    .map(EventCatalog::parse)
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException("Nie mozna odczytac " + RESOURCE, e);
        }
    }

    static EconomicEvent parse(String line) {
        String[] parts = line.split(";", 5);
        if (parts.length != 5) throw new IllegalArgumentException("Zla linia w events.csv: " + line);
        return new EconomicEvent(Integer.parseInt(parts[0].trim()), Integer.parseInt(parts[1].trim()),
                EventType.valueOf(parts[2].trim()), Set.of(parts[3].trim().split("\\s+")), parts[4].trim());
    }
}
