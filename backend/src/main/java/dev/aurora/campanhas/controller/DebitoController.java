package dev.aurora.campanhas.controller;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import dev.aurora.campanhas.model.ImportacaoDeDebitos;
import dev.aurora.campanhas.model.ImpressaoDeDebito;
import dev.aurora.campanhas.service.DebitoService;
import dev.aurora.comum.RegraVioladaException;
import dev.aurora.contexto.ExigePermissao;
import org.jspecify.annotations.Nullable;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Débitos dos imóveis cortados (ADR 0054): importação do arquivo da concessionária e as
 * impressões feitas no campo. O nome do titular nunca volta nestas respostas.
 */
@RestController
@RequestMapping("/api/v1")
class DebitoController {

	static final long TAMANHO_MAXIMO = 50L * 1024 * 1024;

	record ResumoDeDebitosResponse(long imoveis, long faturas, BigDecimal total, @Nullable Instant posicaoEm) {
	}

	record RejeicaoDeDebitoResponse(int linha, String motivo) {
	}

	/**
	 * @param substituidos imóveis da posição anterior que saíram (pagos ou negociados)
	 */
	record ImportacaoDeDebitosResponse(int linhas, int imoveis, int faturas, BigDecimal total, int substituidos,
			int rejeitadas, List<RejeicaoDeDebitoResponse> rejeicoes) {

		static ImportacaoDeDebitosResponse de(ImportacaoDeDebitos i) {
			return new ImportacaoDeDebitosResponse(i.linhas(), i.imoveis(), i.faturas(), i.total(), i.substituidos(),
					i.rejeitadas(),
					i.rejeicoes().stream().map(r -> new RejeicaoDeDebitoResponse(r.linha(), r.motivo())).toList());
		}

	}

	record ImpressaoDeDebitoWebResponse(UUID id, String usuarioNome, BigDecimal total, int faturas,
			Instant ocorridoEm) {

		static ImpressaoDeDebitoWebResponse de(ImpressaoDeDebito i) {
			return new ImpressaoDeDebitoWebResponse(i.id(), i.usuarioNome(), i.total(), i.faturas(), i.ocorridoEm());
		}

	}

	private final DebitoService debitos;

	DebitoController(DebitoService debitos) {
		this.debitos = debitos;
	}

	@GetMapping("/debitos")
	@ExigePermissao("debito:importar")
	ResumoDeDebitosResponse resumo() {
		var r = debitos.resumo();
		return new ResumoDeDebitosResponse(r.imoveis(), r.faturas(), r.total(), r.posicaoEm());
	}

	/**
	 * CSV {@code matricula;nome_titular;referencia;vencimento;valor;codigo_barras;pix},
	 * uma linha por fatura; substitui a posição dos imóveis do escopo.
	 */
	@PostMapping(path = "/debitos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@ExigePermissao("debito:importar")
	ImportacaoDeDebitosResponse importar(@RequestPart("arquivo") MultipartFile arquivo) throws IOException {
		if (arquivo.getSize() > TAMANHO_MAXIMO) {
			throw new RegraVioladaException("O arquivo passa de 50 MB.");
		}
		try (var entrada = arquivo.getInputStream()) {
			return ImportacaoDeDebitosResponse.de(debitos.importar(entrada));
		}
	}

	/** Impressões do débito feitas pelo agente nesta OS, da mais recente. */
	@GetMapping("/ordens/{os}/impressoes-de-debito")
	@ExigePermissao("os:programar")
	List<ImpressaoDeDebitoWebResponse> impressoes(@PathVariable UUID os) {
		return debitos.impressoesDaOrdem(os).stream().map(ImpressaoDeDebitoWebResponse::de).toList();
	}

}
