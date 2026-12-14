package dev.aurora.campanhas.model;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PixCopiaEColaTest {

	/** Exemplo do manual do BR Code do Banco Central. */
	private static final String ESTATICO = "00020126580014br.gov.bcb.pix0136123e4567-e12b-12d1-a456-426655440000"
			+ "5204000053039865802BR5913Fulano de Tal6008BRASILIA62070503***63041D3D";

	private static final String DINAMICO = "00020101021226820014br.gov.bcb.pix2560pix.banco.com.br/qr/v2/cobv/"
			+ "9d36b84fc70b478fb95c12729b90ca255204000053039865406123.455802BR5913SANEAMENTO SA6007LIMEIRA"
			+ "62070503***63041B83";

	@Test
	void estaticoDoManual() {
		var pix = PixCopiaECola.ler(ESTATICO);
		assertThat(pix.chave()).isEqualTo("123e4567-e12b-12d1-a456-426655440000");
		assertThat(pix.url()).isNull();
		assertThat(pix.valor()).isNull();
	}

	@Test
	void dinamicoComValorEDominio() {
		var pix = PixCopiaECola.ler(DINAMICO);
		assertThat(pix.chave()).isNull();
		assertThat(pix.valor()).isEqualByComparingTo("123.45");
		assertThat(pix.dominio()).isEqualTo("pix.banco.com.br");
		assertThat(pix.doPsp("pix.banco.com.br")).isTrue();
		assertThat(pix.doPsp("banco.com.br")).isTrue();
		assertThat(pix.doPsp("outrobanco.com.br")).isFalse();
		assertThat(pix.doPsp("co.com.br")).isFalse();
	}

	@Test
	void textoAlteradoOuCortadoERecusado() {
		assertThatThrownBy(() -> PixCopiaECola.ler(ESTATICO.replace("Fulano", "Golpe1"))).hasMessageContaining("CRC");
		assertThatThrownBy(() -> PixCopiaECola.ler(ESTATICO.substring(0, ESTATICO.length() - 8)))
			.hasMessageContaining("CRC");
		assertThatThrownBy(() -> PixCopiaECola.ler("texto qualquer que não é pix 123"))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void geradoEhLidoDeVolta() {
		var gerado = PixCopiaECola.gerar("12345678000195", "Saneamento Água Limpa S/A", "Limeira",
				new BigDecimal("87.9"), "AUR-2001002-2026-11");
		var lido = PixCopiaECola.ler(gerado.texto());
		assertThat(lido.chave()).isEqualTo("12345678000195");
		assertThat(lido.valor()).isEqualByComparingTo("87.90");
		assertThat(gerado.texto()).contains("5925SANEAMENTO AGUA LIMPA S/A")
			.contains("6007LIMEIRA")
			.contains("0516AUR2001002202611")
			.contains("540587.90");
	}

}
