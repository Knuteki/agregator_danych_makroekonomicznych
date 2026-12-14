package com.agregator.analysis;

import java.time.LocalDateTime;

/** Raport AI razem z informacja, jaki model i kiedy go przygotowal. */
public record AiAnalysis(AiReport report, String model, LocalDateTime createdAt,
                         long inputTokens, long outputTokens) {
}
