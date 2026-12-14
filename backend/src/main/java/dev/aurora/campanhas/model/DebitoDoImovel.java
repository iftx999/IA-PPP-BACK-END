package dev.aurora.campanhas.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import org.jspecify.annotations.Nullable;

/**
 * Débito de um imóvel cortado para o comprovante do app (ADR 0054).
 *
 * @param posicaoEm quando a concessionária mandou esta posição (a importação)
 * @param recebedor nome do recebedor do Pix, se houver chave cadastrada
 * @param impressoEm última impressão nesta OS, se houve
 */
public record DebitoDoImovel(String matricula, String nomeTitular, BigDecimal total, Instant posicaoEm,
		@Nullable String recebedor, List<Fatura> faturas, @Nullable Instant impressoEm) {

	public DebitoDoImovel {
		faturas = List.copyOf(faturas);
	}

	/**
	 * @param pix copia-e-cola do arquivo ou gerado com a chave cadastrada; nulo sem
	 * recebedor
	 */
	public record Fatura(YearMonth referencia, LocalDate vencimento, BigDecimal valor, String codigoBarras,
			String linhaDigitavel, @Nullable String pix) {
	}

}
