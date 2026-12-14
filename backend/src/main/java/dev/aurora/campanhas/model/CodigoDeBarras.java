package dev.aurora.campanhas.model;

import java.math.BigDecimal;

import org.jspecify.annotations.Nullable;

/**
 * Código de barras de uma fatura (ADR 0054), conferido pelos dígitos verificadores da
 * FEBRABAN: arrecadação (concessionárias, começa por 8; 44 dígitos ou linha digitável de
 * 48) ou boleto bancário (44 dígitos ou linha digitável de 47). Guarda o código de 44 e
 * deriva a linha digitável para a impressão.
 *
 * @param codigo os 44 dígitos do código de barras
 * @param valor valor embutido no código, quando ele traz (arrecadação com valor efetivo,
 * boleto com valor diferente de zero)
 */
public record CodigoDeBarras(String codigo, Tipo tipo, @Nullable BigDecimal valor) {

	public enum Tipo {

		ARRECADACAO, BOLETO

	}

	/**
	 * Lê o código de barras ou a linha digitável (pontuação e espaços são ignorados).
	 * @throws IllegalArgumentException com o motivo, se não for um código válido
	 */
	public static CodigoDeBarras ler(String bruto) {
		var d = bruto.replaceAll("[\\s.\\-]", "");
		if (!d.matches("[0-9]+")) {
			throw new IllegalArgumentException("Código de barras só com números.");
		}
		return switch (d.length()) {
			case 44 -> d.charAt(0) == '8' ? arrecadacao(d) : boleto(d);
			case 48 -> arrecadacao(daLinhaDeArrecadacao(d));
			case 47 -> boleto(daLinhaDeBoleto(d));
			default -> throw new IllegalArgumentException(
					"Código de barras com " + d.length() + " dígitos: use 44, ou a linha digitável de 47 ou 48.");
		};
	}

	/** Linha digitável para a impressão, com a pontuação de costume. */
	public String linhaDigitavel() {
		var c = codigo;
		if (tipo == Tipo.ARRECADACAO) {
			var modulo11 = c.charAt(2) == '8' || c.charAt(2) == '9';
			var linha = new StringBuilder();
			for (int i = 0; i < 4; i++) {
				var bloco = c.substring(i * 11, i * 11 + 11);
				if (i > 0) {
					linha.append(' ');
				}
				linha.append(bloco).append('-').append(modulo11 ? modulo11Arrecadacao(bloco) : modulo10(bloco));
			}
			return linha.toString();
		}
		var campo1 = c.substring(0, 4) + c.substring(19, 24);
		var campo2 = c.substring(24, 34);
		var campo3 = c.substring(34, 44);
		campo1 += modulo10(campo1);
		campo2 += modulo10(campo2);
		campo3 += modulo10(campo3);
		return campo1.substring(0, 5) + "." + campo1.substring(5) + " " + campo2.substring(0, 5) + "."
				+ campo2.substring(5) + " " + campo3.substring(0, 5) + "." + campo3.substring(5) + " " + c.charAt(4)
				+ " " + c.substring(5, 19);
	}

	private static CodigoDeBarras arrecadacao(String c) {
		var identificador = c.charAt(2);
		if (identificador < '6' || identificador > '9') {
			throw new IllegalArgumentException("Código de arrecadação com identificador de valor inválido.");
		}
		var corpo = c.substring(0, 3) + c.substring(4);
		var modulo11 = identificador == '8' || identificador == '9';
		var dv = modulo11 ? modulo11Arrecadacao(corpo) : modulo10(corpo);
		if (c.charAt(3) - '0' != dv) {
			throw new IllegalArgumentException("Dígito verificador do código de barras não confere.");
		}
		BigDecimal valor = null;
		if (identificador == '6' || identificador == '8') {
			valor = centavos(c.substring(4, 15));
		}
		return new CodigoDeBarras(c, Tipo.ARRECADACAO, valor);
	}

	private static CodigoDeBarras boleto(String c) {
		var corpo = c.substring(0, 4) + c.substring(5);
		if (c.charAt(4) - '0' != modulo11Boleto(corpo)) {
			throw new IllegalArgumentException("Dígito verificador do código de barras não confere.");
		}
		return new CodigoDeBarras(c, Tipo.BOLETO, centavos(c.substring(9, 19)));
	}

	private static String daLinhaDeArrecadacao(String l) {
		if (l.charAt(0) != '8') {
			throw new IllegalArgumentException("Linha digitável de 48 dígitos é de arrecadação e começa por 8.");
		}
		var modulo11 = l.charAt(2) == '8' || l.charAt(2) == '9';
		var codigo = new StringBuilder();
		for (int i = 0; i < 4; i++) {
			var bloco = l.substring(i * 12, i * 12 + 11);
			var dv = modulo11 ? modulo11Arrecadacao(bloco) : modulo10(bloco);
			if (l.charAt(i * 12 + 11) - '0' != dv) {
				throw new IllegalArgumentException("Dígito do bloco " + (i + 1) + " da linha digitável não confere.");
			}
			codigo.append(bloco);
		}
		return codigo.toString();
	}

	private static String daLinhaDeBoleto(String l) {
		if (modulo10(l.substring(0, 9)) != l.charAt(9) - '0' || modulo10(l.substring(10, 20)) != l.charAt(20) - '0'
				|| modulo10(l.substring(21, 31)) != l.charAt(31) - '0') {
			throw new IllegalArgumentException("Dígito de um campo da linha digitável não confere.");
		}
		return l.substring(0, 4) + l.charAt(32) + l.substring(33, 47) + l.substring(4, 9) + l.substring(10, 20)
				+ l.substring(21, 31);
	}

	private static @Nullable BigDecimal centavos(String digitos) {
		var valor = new BigDecimal(digitos).movePointLeft(2);
		return valor.signum() == 0 ? null : valor;
	}

	/** Módulo 10 da FEBRABAN: pesos 2 e 1 da direita, somando os algarismos. */
	static int modulo10(String numero) {
		int soma = 0;
		int peso = 2;
		for (int i = numero.length() - 1; i >= 0; i--) {
			int produto = (numero.charAt(i) - '0') * peso;
			soma += produto > 9 ? produto - 9 : produto;
			peso = peso == 2 ? 1 : 2;
		}
		int resto = soma % 10;
		return resto == 0 ? 0 : 10 - resto;
	}

	private static int somaModulo11(String numero) {
		int soma = 0;
		int peso = 2;
		for (int i = numero.length() - 1; i >= 0; i--) {
			soma += (numero.charAt(i) - '0') * peso;
			peso = peso == 9 ? 2 : peso + 1;
		}
		return soma;
	}

	/** Módulo 11 da arrecadação: resto 0 ou 1 dá 0. */
	static int modulo11Arrecadacao(String numero) {
		int dv = 11 - somaModulo11(numero) % 11;
		return dv >= 10 ? 0 : dv;
	}

	/** Módulo 11 do boleto: 0, 10 e 11 viram 1. */
	static int modulo11Boleto(String numero) {
		int dv = 11 - somaModulo11(numero) % 11;
		return dv == 0 || dv >= 10 ? 1 : dv;
	}

}
