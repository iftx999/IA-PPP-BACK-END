package dev.aurora.campanhas;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

/**
 * Débitos dos imóveis cortados (ADR 0054) para os demais módulos: o relatório do titular
 * (ADR 0041) mostra o nome e as faturas que a Aurora guarda.
 */
public interface DebitosDosImoveis {

	/** Débito da matrícula no escopo de quem consulta, com o nome decifrado. */
	Optional<Debito> daMatricula(String matricula);

	/**
	 * @param posicaoEm quando a concessionária mandou esta posição
	 * @param impressoes quantas vezes o débito foi impresso no campo
	 */
	record Debito(String nomeTitular, BigDecimal total, Instant posicaoEm, List<Fatura> faturas, int impressoes) {

		public Debito {
			faturas = List.copyOf(faturas);
		}

	}

	record Fatura(YearMonth referencia, LocalDate vencimento, BigDecimal valor) {
	}

}
