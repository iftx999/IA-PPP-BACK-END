package dev.aurora.campanhas.model;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Exemplos gerados por uma implementação à parte das regras da FEBRABAN (não por esta
 * classe).
 */
class CodigoDeBarrasTest {

	@Test
	void arrecadacaoComValorEModulo10() {
		var c = CodigoDeBarras.ler("82680000001234500012026110000000001234567000");
		assertThat(c.tipo()).isEqualTo(CodigoDeBarras.Tipo.ARRECADACAO);
		assertThat(c.valor()).isEqualByComparingTo("123.45");
		assertThat(c.linhaDigitavel()).isEqualTo("82680000001-8 23450001202-1 61100000000-4 01234567000-9");
		// A linha digitável, com pontuação, dá o mesmo código.
		assertThat(CodigoDeBarras.ler("826800000018 234500012021 611000000004 012345670009").codigo())
			.isEqualTo(c.codigo());
	}

	@Test
	void arrecadacaoComValorEModulo11() {
		var c = CodigoDeBarras.ler("828600000002987000010009000000000000000000000000");
		assertThat(c.codigo()).isEqualTo("82860000000987000010000000000000000000000000");
		assertThat(c.valor()).isEqualByComparingTo(new BigDecimal("98.70"));
	}

	@Test
	void arrecadacaoPorReferenciaNaoTemValor() {
		var c = CodigoDeBarras.ler("827700000009000000011114111111111113111111111113");
		assertThat(c.valor()).isNull();
	}

	@Test
	void boletoBancario() {
		var c = CodigoDeBarras.ler("00190.00009 02026.110011 23456.789017 3 12340000015075");
		assertThat(c.tipo()).isEqualTo(CodigoDeBarras.Tipo.BOLETO);
		assertThat(c.codigo()).isEqualTo("00193123400000150750000002026110012345678901");
		assertThat(c.valor()).isEqualByComparingTo("150.75");
		assertThat(c.linhaDigitavel()).isEqualTo("00190.00009 02026.110011 23456.789017 3 12340000015075");
	}

	@Test
	void digitoErradoOuTamanhoErradoSaoRecusados() {
		assertThatThrownBy(() -> CodigoDeBarras.ler("82690000001234500012026110000000001234567000"))
			.hasMessageContaining("Dígito verificador");
		assertThatThrownBy(() -> CodigoDeBarras.ler("826800000018234500012021611000000004012345670008"))
			.hasMessageContaining("bloco 4");
		assertThatThrownBy(() -> CodigoDeBarras.ler("00190.00009 02026.110011 23456.789018 3 12340000015075"))
			.hasMessageContaining("campo");
		assertThatThrownBy(() -> CodigoDeBarras.ler("00193123400000150750000002026110012345678902"))
			.hasMessageContaining("Dígito verificador");
		assertThatThrownBy(() -> CodigoDeBarras.ler("123")).hasMessageContaining("3 dígitos");
		assertThatThrownBy(() -> CodigoDeBarras.ler("8268000000A")).hasMessageContaining("só com números");
	}

}
