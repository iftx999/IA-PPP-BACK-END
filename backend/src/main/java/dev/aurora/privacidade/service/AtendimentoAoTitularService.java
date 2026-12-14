package dev.aurora.privacidade.service;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.UUID;
import java.util.stream.Collectors;

import dev.aurora.auditoria.Auditoria;
import dev.aurora.auditoria.TipoEvento;
import dev.aurora.campanhas.DebitosDosImoveis;
import dev.aurora.comum.Matricula;
import dev.aurora.comum.RecursoNaoEncontradoException;
import dev.aurora.privacidade.model.RelatorioDoTitular;
import dev.aurora.privacidade.model.RelatorioDoTitular.ConteudoDaFoto;
import dev.aurora.privacidade.repository.TitularRepository;
import org.jspecify.annotations.Nullable;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Relatório do titular (ADR 0041). Cada emissão e cada foto entregue vão para a trilha
 * com o protocolo do pedido, se achou dados e quantos, e a matrícula só mascarada: a
 * trilha não vira uma segunda cópia do dado pessoal.
 */
@Service
public class AtendimentoAoTitularService {

	private final TitularRepository titulares;

	private final Auditoria auditoria;

	private final Clock relogio;

	private final DebitosDosImoveis debitos;

	@Autowired
	AtendimentoAoTitularService(TitularRepository titulares, Auditoria auditoria, DebitosDosImoveis debitos) {
		this(titulares, auditoria, Clock.systemUTC(), debitos);
	}

	AtendimentoAoTitularService(TitularRepository titulares, Auditoria auditoria, Clock relogio,
			DebitosDosImoveis debitos) {
		this.titulares = titulares;
		this.auditoria = auditoria;
		this.relogio = relogio;
		this.debitos = debitos;
	}

	@Transactional
	public RelatorioDoTitular relatorio(String matricula, String protocolo) {
		var fotosPorOrdem = titulares.fotos(matricula)
			.stream()
			.collect(Collectors.groupingBy(RelatorioDoTitular.Foto::ordemId));
		var ordens = titulares.ordens(matricula)
			.stream()
			.map(o -> o.comFotos(fotosPorOrdem.getOrDefault(o.id(), java.util.List.of())))
			.toList();
		var relatorio = new RelatorioDoTitular(matricula, protocolo, relogio.instant(), titulares.situacoes(matricula),
				titulares.localizacao(matricula).orElse(null), titulares.endereco(matricula).orElse(null),
				titulares.contato(matricula).orElse(null), ordens, titulares.avisosDeChegada(matricula),
				debitos.daMatricula(matricula)
					.map(d -> new RelatorioDoTitular.Debito(d.nomeTitular(), d.total(), d.posicaoEm(),
							d.faturas()
								.stream()
								.map(f -> new RelatorioDoTitular.Fatura(f.referencia(), f.vencimento(), f.valor()))
								.toList(),
							d.impressoes()))
					.orElse(null));
		var detalhes = new LinkedHashMap<String, @Nullable Object>();
		detalhes.put("protocolo", protocolo);
		detalhes.put("matricula", Matricula.mascarar(matricula));
		detalhes.put("encontrado", relatorio.encontrado());
		detalhes.put("competencias", relatorio.situacoes().size());
		detalhes.put("endereco", relatorio.endereco() != null);
		detalhes.put("contato", relatorio.contato() != null);
		detalhes.put("ordensDeServico", relatorio.ordens().size());
		detalhes.put("fotos", relatorio.fotos());
		detalhes.put("avisosDeChegada", relatorio.avisosDeChegada().size());
		detalhes.put("debito", relatorio.debito() != null);
		auditoria.registrar(TipoEvento.ATENDIMENTO_AO_TITULAR, "titular", detalhes);
		return relatorio;
	}

	/** Foto de uma OS da matrícula, para entregar ao titular junto com o relatório. */
	@Transactional
	public ConteudoDaFoto foto(String matricula, String protocolo, UUID foto) {
		var conteudo = titulares.conteudoDaFoto(matricula, foto).orElseThrow(RecursoNaoEncontradoException::new);
		var detalhes = new LinkedHashMap<String, @Nullable Object>();
		detalhes.put("protocolo", protocolo);
		detalhes.put("matricula", Matricula.mascarar(matricula));
		detalhes.put("foto", foto.toString());
		auditoria.registrar(TipoEvento.ATENDIMENTO_AO_TITULAR, "titular", detalhes);
		return conteudo;
	}

}
