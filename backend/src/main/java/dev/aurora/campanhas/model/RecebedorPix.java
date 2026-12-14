package dev.aurora.campanhas.model;

import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

/**
 * Chave Pix recebedora da empresa numa unidade (ADR 0054): confere os Pix do arquivo de
 * débitos e gera o Pix das faturas que vêm sem ele.
 *
 * @param dominioPsp domínio do PSP que emite os Pix dinâmicos da empresa
 */
public record RecebedorPix(UUID unidadeId, String unidadeNome, TipoChave tipoChave, String chave, String nome,
		String cidade, @Nullable String dominioPsp, Instant atualizadoEm) {

	public enum TipoChave {

		CPF, CNPJ, EMAIL, TELEFONE, ALEATORIA

	}

	/** A chave do Pix é esta (comparada na forma normalizada do tipo). */
	public boolean ehAChave(String outra) {
		try {
			return chave.equals(normalizar(tipoChave, outra));
		}
		catch (IllegalArgumentException erro) {
			return false;
		}
	}

	/**
	 * Forma canônica da chave, como vai no Pix: CPF e CNPJ só com os caracteres, e-mail
	 * em minúsculas, telefone em +55 e chave aleatória em minúsculas.
	 * @throws IllegalArgumentException com o motivo, se a chave não vale para o tipo
	 */
	public static String normalizar(TipoChave tipo, String bruta) {
		var chave = bruta.strip();
		return switch (tipo) {
			case CPF -> {
				var d = chave.replaceAll("[.\\-\\s]", "");
				if (!d.matches("[0-9]{11}") || d.chars().distinct().count() == 1 || !dvCpfValido(d)) {
					throw new IllegalArgumentException("CPF inválido.");
				}
				yield d;
			}
			case CNPJ -> {
				var d = chave.replaceAll("[./\\-\\s]", "").toUpperCase(Locale.ROOT);
				if (!d.matches("[0-9A-Z]{12}[0-9]{2}") || d.chars().distinct().count() == 1 || !dvCnpjValido(d)) {
					throw new IllegalArgumentException("CNPJ inválido.");
				}
				yield d;
			}
			case EMAIL -> {
				var e = chave.toLowerCase(Locale.ROOT);
				if (e.length() > 77 || !e.matches("[a-z0-9._%+\\-]+@[a-z0-9.\\-]+\\.[a-z]{2,}")) {
					throw new IllegalArgumentException("E-mail inválido.");
				}
				yield e;
			}
			case TELEFONE -> {
				var d = chave.replaceAll("\\D", "");
				if (d.startsWith("55") && (d.length() == 12 || d.length() == 13)) {
					d = d.substring(2);
				}
				if ((d.length() != 10 && d.length() != 11) || d.charAt(0) == '0') {
					throw new IllegalArgumentException("Telefone inválido: use DDD e número.");
				}
				yield "+55" + d;
			}
			case ALEATORIA -> {
				var a = chave.toLowerCase(Locale.ROOT);
				if (!a.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")) {
					throw new IllegalArgumentException("Chave aleatória inválida (formato de UUID).");
				}
				yield a;
			}
		};
	}

	private static boolean dvCpfValido(String d) {
		for (int n = 9; n <= 10; n++) {
			int soma = 0;
			for (int i = 0; i < n; i++) {
				soma += (d.charAt(i) - '0') * (n + 1 - i);
			}
			int dv = soma * 10 % 11 % 10;
			if (dv != d.charAt(n) - '0') {
				return false;
			}
		}
		return true;
	}

	/** Vale para o CNPJ numérico e o alfanumérico (valor do caractere = ASCII − 48). */
	private static boolean dvCnpjValido(String d) {
		int[] pesos = { 6, 5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2 };
		for (int n = 12; n <= 13; n++) {
			int soma = 0;
			for (int i = 0; i < n; i++) {
				soma += (d.charAt(i) - '0') * pesos[i + 13 - n];
			}
			int resto = soma % 11;
			int dv = resto < 2 ? 0 : 11 - resto;
			if (dv != d.charAt(n) - '0') {
				return false;
			}
		}
		return true;
	}

}
