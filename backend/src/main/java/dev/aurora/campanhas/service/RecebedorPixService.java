package dev.aurora.campanhas.service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import dev.aurora.auditoria.Auditoria;
import dev.aurora.auditoria.TipoEvento;
import dev.aurora.campanhas.model.PixCopiaECola;
import dev.aurora.campanhas.model.RecebedorPix;
import dev.aurora.campanhas.repository.DebitoRepository;
import dev.aurora.comum.AcessoNegadoException;
import dev.aurora.comum.RecursoNaoEncontradoException;
import dev.aurora.comum.RegraVioladaException;
import dev.aurora.contexto.ContextoAcesso;
import dev.aurora.unidades.Unidades;
import org.jspecify.annotations.Nullable;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Chave Pix recebedora da empresa por unidade (ADR 0054). Quem cadastra precisa de
 * {@code recebedor:gerenciar} na própria unidade; cada troca vai para a trilha.
 */
@Service
public class RecebedorPixService {

	static final String PERMISSAO = "recebedor:gerenciar";

	private final DebitoRepository debitos;

	private final Unidades unidades;

	private final Auditoria auditoria;

	RecebedorPixService(DebitoRepository debitos, Unidades unidades, Auditoria auditoria) {
		this.debitos = debitos;
		this.unidades = unidades;
		this.auditoria = auditoria;
	}

	@Transactional(readOnly = true)
	public List<RecebedorPix> listar() {
		return debitos.recebedores();
	}

	@Transactional
	public RecebedorPix gravar(UUID unidade, RecebedorPix.TipoChave tipo, String chave, String nome, String cidade,
			@Nullable String dominioPsp) {
		exigirNaUnidade(unidade);
		String normal;
		try {
			normal = RecebedorPix.normalizar(tipo, chave);
		}
		catch (IllegalArgumentException erro) {
			throw new RegraVioladaException(erro.getMessage());
		}
		var nomePix = PixCopiaECola.ascii(nome, 25);
		var cidadePix = PixCopiaECola.ascii(cidade, 15);
		if (nomePix.isEmpty() || cidadePix.isEmpty()) {
			throw new RegraVioladaException("Informe o nome e a cidade do recebedor.");
		}
		String psp = null;
		if (dominioPsp != null && !dominioPsp.isBlank()) {
			psp = dominioPsp.strip().toLowerCase(Locale.ROOT).replaceFirst("^[a-z]+://", "").replaceFirst("/.*$", "");
			if (!psp.matches("[a-z0-9-]+(\\.[a-z0-9-]+)+") || psp.length() > 100) {
				throw new RegraVioladaException("Domínio do PSP inválido (ex.: pix.banco.com.br).");
			}
		}
		var anterior = debitos.recebedor(unidade);
		debitos.gravarRecebedor(unidade, tipo, normal, nomePix, cidadePix, psp, OrdemServicoService.usuario());
		var detalhes = new LinkedHashMap<String, @Nullable Object>();
		detalhes.put("unidade", unidade.toString());
		detalhes.put("tipoChave", tipo.name());
		detalhes.put("chave", normal);
		detalhes.put("chaveAnterior", anterior.map(RecebedorPix::chave).orElse(null));
		detalhes.put("dominioPsp", psp);
		auditoria.registrar(TipoEvento.RECEBEDOR_PIX_ALTERADO, "recebedor-pix/" + unidade, detalhes);
		return debitos.recebedor(unidade).orElseThrow();
	}

	@Transactional
	public void remover(UUID unidade) {
		exigirNaUnidade(unidade);
		var anterior = debitos.recebedor(unidade).orElseThrow(RecursoNaoEncontradoException::new);
		debitos.removerRecebedor(unidade);
		var detalhes = new LinkedHashMap<String, @Nullable Object>();
		detalhes.put("unidade", unidade.toString());
		detalhes.put("chaveAnterior", anterior.chave());
		auditoria.registrar(TipoEvento.RECEBEDOR_PIX_ALTERADO, "recebedor-pix/" + unidade, detalhes);
	}

	private void exigirNaUnidade(UUID unidade) {
		var caminho = unidades.caminhoNoEscopo(unidade).orElseThrow(RecursoNaoEncontradoException::new);
		if (!ContextoAcesso.exigir().podeEm(PERMISSAO, caminho)) {
			throw new AcessoNegadoException("Você não pode alterar o recebedor desta unidade.", "SEM_PERMISSAO");
		}
	}

}
