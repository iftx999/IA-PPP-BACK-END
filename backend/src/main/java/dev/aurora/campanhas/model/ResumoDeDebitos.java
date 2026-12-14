package dev.aurora.campanhas.model;

import java.math.BigDecimal;
import java.time.Instant;

import org.jspecify.annotations.Nullable;

/** Débitos do escopo e a data da última importação (ADR 0054). */
public record ResumoDeDebitos(long imoveis, long faturas, BigDecimal total, @Nullable Instant posicaoEm) {
}
