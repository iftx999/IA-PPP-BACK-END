package dev.aurora.campanhas.model;

import java.time.Instant;
import java.util.UUID;

import dev.aurora.campanhas.model.RecebedorPix.TipoChave;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RecebedorPixTest {

	@Test
	void chavesNormalizadas() {
		assertThat(RecebedorPix.normalizar(TipoChave.CPF, "529.982.247-25")).isEqualTo("52998224725");
		assertThat(RecebedorPix.normalizar(TipoChave.CNPJ, "11.222.333/0001-81")).isEqualTo("11222333000181");
		// CNPJ alfanumérico (exemplo da Receita Federal).
		assertThat(RecebedorPix.normalizar(TipoChave.CNPJ, "12.abc.345/01de-35")).isEqualTo("12ABC34501DE35");
		assertThat(RecebedorPix.normalizar(TipoChave.EMAIL, " Pix@Saneamento.COM.br "))
			.isEqualTo("pix@saneamento.com.br");
		assertThat(RecebedorPix.normalizar(TipoChave.TELEFONE, "(19) 99876-5432")).isEqualTo("+5519998765432");
		assertThat(RecebedorPix.normalizar(TipoChave.TELEFONE, "+55 19 99876-5432")).isEqualTo("+5519998765432");
		assertThat(RecebedorPix.normalizar(TipoChave.ALEATORIA, "123E4567-E12B-12D1-A456-426655440000"))
			.isEqualTo("123e4567-e12b-12d1-a456-426655440000");
	}

	@Test
	void chavesInvalidas() {
		assertThatThrownBy(() -> RecebedorPix.normalizar(TipoChave.CPF, "529.982.247-26")).hasMessage("CPF inválido.");
		assertThatThrownBy(() -> RecebedorPix.normalizar(TipoChave.CPF, "111.111.111-11")).hasMessage("CPF inválido.");
		assertThatThrownBy(() -> RecebedorPix.normalizar(TipoChave.CNPJ, "11.222.333/0001-82"))
			.hasMessage("CNPJ inválido.");
		assertThatThrownBy(() -> RecebedorPix.normalizar(TipoChave.EMAIL, "sem-arroba")).hasMessage("E-mail inválido.");
		assertThatThrownBy(() -> RecebedorPix.normalizar(TipoChave.ALEATORIA, "123")).hasMessageContaining("aleatória");
	}

	@Test
	void conferenciaDaChaveDoPix() {
		var r = new RecebedorPix(UUID.randomUUID(), "Concessão", TipoChave.CNPJ, "11222333000181", "SANEAMENTO",
				"LIMEIRA", null, Instant.now());
		assertThat(r.ehAChave("11.222.333/0001-81")).isTrue();
		assertThat(r.ehAChave("11222333000181")).isTrue();
		assertThat(r.ehAChave("52998224725")).isFalse();
		assertThat(r.ehAChave("golpe@exemplo.com")).isFalse();
	}

}
