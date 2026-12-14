package dev.aurora.campanhas.model;

import java.math.BigDecimal;
import java.util.List;

/**
 * Resultado da importação dos débitos (ADR 0054).
 *
 * @param imoveis imóveis com débito na nova posição
 * @param substituidos imóveis da posição anterior que saíram (pagos ou negociados)
 * @param rejeitadas linhas recusadas (a matrícula com alguma linha recusada fica fora)
 * @param rejeicoes as primeiras 100 linhas recusadas, com o motivo
 */
public record ImportacaoDeDebitos(int linhas, int imoveis, int faturas, BigDecimal total, int substituidos,
		int rejeitadas, List<Rejeicao> rejeicoes) {

	public ImportacaoDeDebitos {
		rejeicoes = List.copyOf(rejeicoes);
	}

	public record Rejeicao(int linha, String motivo) {
	}

}
