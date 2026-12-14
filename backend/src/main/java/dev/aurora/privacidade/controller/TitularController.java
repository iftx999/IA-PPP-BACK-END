package dev.aurora.privacidade.controller;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

import dev.aurora.contexto.ExigePermissao;
import dev.aurora.privacidade.model.RelatorioDoTitular;
import dev.aurora.privacidade.service.AtendimentoAoTitularService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Atendimento ao titular (LGPD, art. 18, I e II; ADR 0041). A matrícula vai no corpo, não
 * na URL, para não parar nos logs de acesso; o protocolo é o do pedido do titular no
 * canal do encarregado.
 */
@RestController
@RequestMapping("/api/v1/titulares")
@ExigePermissao("titular:atender")
class TitularController {

	record PedidoDoTitularRequest(@NotBlank @Size(max = 40) String matricula,
			@NotBlank @Size(max = 60) String protocolo) {
	}

	record TitularSituacaoResponse(YearMonth competencia, String situacao, @Nullable String motivoCorte,
			String unidadeNome, String fonte, Instant atualizadoEm) {
	}

	record TitularLocalizacaoResponse(double longitude, double latitude, String origem, String precisao,
			String unidadeNome, Instant atualizadoEm) {
	}

	record TitularEnderecoResponse(@Nullable String tipo, String logradouro, @Nullable String bairro,
			@Nullable String numero, @Nullable String complemento, String unidadeNome, Instant atualizadoEm) {
	}

	record TitularContatoResponse(String finalTelefone, Instant atualizadoEm) {
	}

	record TitularFotoResponse(UUID id, @Nullable String parametro, String tipoMidia, int tamanho, Instant tiradaEm) {
	}

	record TitularOrdemResponse(UUID id, long numero, @Nullable String campanha, String servico, String status,
			Instant prazo, @Nullable String equipe, @Nullable String motivo, @Nullable String observacao,
			@Nullable Instant resultadoEm, Instant criadaEm, List<TitularFotoResponse> fotos) {
	}

	record TitularAvisoResponse(long numeroDaOrdem, String situacao, String finalTelefone, int minutos,
			Instant ocorridoEm) {
	}

	record TitularFaturaResponse(YearMonth referencia, LocalDate vencimento, BigDecimal valor) {
	}

	/** Débito do imóvel cortado (ADR 0054), com o nome do titular como veio. */
	record TitularDebitoResponse(String nomeTitular, BigDecimal total, Instant posicaoEm,
			List<TitularFaturaResponse> faturas, int impressoes) {
	}

	record RelatorioDoTitularResponse(String matricula, String protocolo, Instant emitidoEm, boolean encontrado,
			List<TitularSituacaoResponse> situacoes, @Nullable TitularLocalizacaoResponse localizacao,
			@Nullable TitularEnderecoResponse endereco, @Nullable TitularContatoResponse contato,
			List<TitularOrdemResponse> ordens, List<TitularAvisoResponse> avisosDeChegada,
			@Nullable TitularDebitoResponse debito) {

		static RelatorioDoTitularResponse de(RelatorioDoTitular r) {
			var l = r.localizacao();
			var e = r.endereco();
			var c = r.contato();
			var d = r.debito();
			return new RelatorioDoTitularResponse(r.matricula(), r.protocolo(), r.emitidoEm(), r.encontrado(),
					r.situacoes()
						.stream()
						.map(s -> new TitularSituacaoResponse(s.competencia(), s.situacao(), s.motivoCorte(),
								s.unidadeNome(), s.fonte(), s.atualizadoEm()))
						.toList(),
					l == null ? null
							: new TitularLocalizacaoResponse(l.longitude(), l.latitude(), l.origem(), l.precisao(),
									l.unidadeNome(), l.atualizadoEm()),
					e == null ? null
							: new TitularEnderecoResponse(e.tipo(), e.logradouro(), e.bairro(), e.numero(),
									e.complemento(), e.unidadeNome(), e.atualizadoEm()),
					c == null ? null : new TitularContatoResponse(c.finalTelefone(), c.atualizadoEm()),
					r.ordens()
						.stream()
						.map(o -> new TitularOrdemResponse(o.id(), o.numero(), o.campanha(), o.servico(), o.status(),
								o.prazo(), o.equipe(), o.motivo(), o.observacao(), o.resultadoEm(), o.criadaEm(),
								o.fotos()
									.stream()
									.map(f -> new TitularFotoResponse(f.id(), f.parametro(), f.tipoMidia(), f.tamanho(),
											f.tiradaEm()))
									.toList()))
						.toList(),
					r.avisosDeChegada()
						.stream()
						.map(a -> new TitularAvisoResponse(a.numeroDaOrdem(), a.situacao(), a.finalTelefone(),
								a.minutos(), a.ocorridoEm()))
						.toList(),
					d == null ? null
							: new TitularDebitoResponse(d.nomeTitular(), d.total(), d.posicaoEm(),
									d.faturas()
										.stream()
										.map(f -> new TitularFaturaResponse(f.referencia(), f.vencimento(), f.valor()))
										.toList(),
									d.impressoes()));
		}
	}

	private final AtendimentoAoTitularService atendimento;

	TitularController(AtendimentoAoTitularService atendimento) {
		this.atendimento = atendimento;
	}

	/**
	 * Confirmação e acesso (art. 18, I e II): tudo o que a Aurora guarda da matrícula.
	 */
	@PostMapping("/relatorio")
	RelatorioDoTitularResponse relatorioDoTitular(@Valid @RequestBody PedidoDoTitularRequest pedido) {
		return RelatorioDoTitularResponse
			.de(atendimento.relatorio(pedido.matricula().strip(), pedido.protocolo().strip()));
	}

	/** Uma foto listada no relatório; só se for de OS da mesma matrícula. */
	@PostMapping("/fotos/{foto}")
	ResponseEntity<byte[]> fotoDoTitular(@PathVariable UUID foto, @Valid @RequestBody PedidoDoTitularRequest pedido) {
		var conteudo = atendimento.foto(pedido.matricula().strip(), pedido.protocolo().strip(), foto);
		return ResponseEntity.ok()
			.contentType(MediaType.parseMediaType(conteudo.tipoMidia()))
			.cacheControl(CacheControl.noStore())
			.header("X-Content-Type-Options", "nosniff")
			.body(conteudo.conteudo());
	}

}
