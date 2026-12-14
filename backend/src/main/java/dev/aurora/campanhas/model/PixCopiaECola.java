package dev.aurora.campanhas.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import org.jspecify.annotations.Nullable;

/**
 * Pix copia-e-cola (BR Code do Banco Central, padrão EMV), lido para conferência e gerado
 * na falta (ADR 0054). A leitura confere a estrutura e o CRC16; quem chama confere a
 * chave ou o domínio do PSP contra o recebedor cadastrado.
 *
 * @param chave chave do Pix estático (subcampo 01 da conta, tag 26)
 * @param url endereço da cobrança do Pix dinâmico (subcampo 25), sem o esquema
 * @param valor valor da tag 54, se houver
 */
public record PixCopiaECola(String texto, @Nullable String chave, @Nullable String url, @Nullable BigDecimal valor) {

	private static final String ARRANJO = "br.gov.bcb.pix";

	/**
	 * @throws IllegalArgumentException com o motivo, se não for um Pix válido
	 */
	public static PixCopiaECola ler(String bruto) {
		var texto = bruto.strip();
		if (texto.length() < 30 || texto.length() > 512) {
			throw new IllegalArgumentException("Pix copia-e-cola com tamanho inválido.");
		}
		var crc = texto.length() - 4;
		if (!texto.startsWith("6304", crc - 4)) {
			throw new IllegalArgumentException("Pix copia-e-cola sem o CRC no fim.");
		}
		if (!crc16(texto.substring(0, crc)).equalsIgnoreCase(texto.substring(crc))) {
			throw new IllegalArgumentException("CRC do Pix copia-e-cola não confere (texto alterado ou cortado).");
		}
		var campos = campos(texto.substring(0, crc - 4));
		if (!"01".equals(campos.get("00"))) {
			throw new IllegalArgumentException("Pix copia-e-cola com versão desconhecida.");
		}
		var conta = campos.get("26");
		if (conta == null) {
			throw new IllegalArgumentException("Pix copia-e-cola sem a conta do recebedor.");
		}
		var subcampos = campos(conta);
		if (!ARRANJO.equalsIgnoreCase(subcampos.get("00"))) {
			throw new IllegalArgumentException("Copia-e-cola não é do Pix.");
		}
		var chave = subcampos.get("01");
		var url = subcampos.get("25");
		if (chave == null && url == null) {
			throw new IllegalArgumentException("Pix copia-e-cola sem chave e sem endereço da cobrança.");
		}
		BigDecimal valor = null;
		var tag54 = campos.get("54");
		if (tag54 != null) {
			try {
				valor = new BigDecimal(tag54).setScale(2, RoundingMode.UNNECESSARY);
			}
			catch (ArithmeticException | NumberFormatException erro) {
				throw new IllegalArgumentException("Valor do Pix copia-e-cola inválido.");
			}
		}
		return new PixCopiaECola(texto, chave, url, valor);
	}

	/**
	 * Pix estático com valor e identificador (tag 62, subcampo 05).
	 * @param identificador só letras e números, até 25
	 */
	public static PixCopiaECola gerar(String chave, String nome, String cidade, BigDecimal valor,
			String identificador) {
		var conta = campo("00", ARRANJO) + campo("01", chave);
		var valorTexto = valor.setScale(2, RoundingMode.UNNECESSARY).toPlainString();
		var semCrc = campo("00", "01") + campo("26", conta) + campo("52", "0000") + campo("53", "986")
				+ campo("54", valorTexto) + campo("58", "BR") + campo("59", ascii(nome, 25))
				+ campo("60", ascii(cidade, 15)) + campo("62", campo("05", txid(identificador))) + "6304";
		var texto = semCrc + crc16(semCrc);
		return new PixCopiaECola(texto, chave, null, valor.setScale(2, RoundingMode.UNNECESSARY));
	}

	/** Domínio da URL do Pix dinâmico, em minúsculas. */
	public @Nullable String dominio() {
		if (url == null) {
			return null;
		}
		var host = URI.create("https://" + url.replaceFirst("^[a-zA-Z]+://", "")).getHost();
		return host == null ? null : host.toLowerCase(Locale.ROOT);
	}

	/**
	 * O domínio da cobrança é o do PSP cadastrado ou um subdomínio dele.
	 */
	public boolean doPsp(String dominioPsp) {
		var d = dominio();
		var psp = dominioPsp.toLowerCase(Locale.ROOT);
		return d != null && (d.equals(psp) || d.endsWith("." + psp));
	}

	/** Sem acento, em maiúsculas e cortado no tamanho (nome e cidade do recebedor). */
	public static String ascii(String texto, int maximo) {
		var limpo = Normalizer.normalize(texto, Normalizer.Form.NFD)
			.replaceAll("\\p{M}", "")
			.replaceAll("[^A-Za-z0-9 .\\-/&]", "")
			.strip()
			.toUpperCase(Locale.ROOT);
		return limpo.substring(0, Math.min(maximo, limpo.length())).strip();
	}

	private static String campo(String id, String valor) {
		if (valor.length() > 99) {
			throw new IllegalArgumentException("Campo " + id + " do Pix passa de 99 caracteres.");
		}
		return id + "%02d".formatted(valor.length()) + valor;
	}

	private static String txid(String identificador) {
		var limpo = identificador.replaceAll("[^A-Za-z0-9]", "");
		return limpo.isEmpty() ? "***" : limpo.substring(0, Math.min(25, limpo.length()));
	}

	private static Map<String, String> campos(String texto) {
		var mapa = new LinkedHashMap<String, String>();
		int i = 0;
		while (i < texto.length()) {
			if (i + 4 > texto.length()) {
				throw new IllegalArgumentException("Pix copia-e-cola malformado.");
			}
			var id = texto.substring(i, i + 2);
			int tamanho;
			try {
				tamanho = Integer.parseInt(texto.substring(i + 2, i + 4));
			}
			catch (NumberFormatException erro) {
				throw new IllegalArgumentException("Pix copia-e-cola malformado.");
			}
			if (!id.matches("[0-9]{2}") || i + 4 + tamanho > texto.length()) {
				throw new IllegalArgumentException("Pix copia-e-cola malformado.");
			}
			mapa.put(id, texto.substring(i + 4, i + 4 + tamanho));
			i += 4 + tamanho;
		}
		return mapa;
	}

	/** CRC16-CCITT (polinômio 0x1021, início 0xFFFF), em 4 dígitos hexadecimais. */
	static String crc16(String texto) {
		int crc = 0xFFFF;
		for (var b : texto.getBytes(StandardCharsets.UTF_8)) {
			crc ^= (b & 0xFF) << 8;
			for (int i = 0; i < 8; i++) {
				crc = (crc & 0x8000) != 0 ? (crc << 1) ^ 0x1021 : crc << 1;
				crc &= 0xFFFF;
			}
		}
		return "%04X".formatted(crc);
	}

}
