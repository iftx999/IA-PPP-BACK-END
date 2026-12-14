package dev.aurora.campanhas.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Débito impresso pelo agente numa OS (ADR 0054). */
public record ImpressaoDeDebito(UUID id, UUID osId, String usuarioNome, BigDecimal total, int faturas,
		Instant ocorridoEm) {
}
