package dev.aurora.campanhas.service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import dev.aurora.auditoria.Auditoria;
import dev.aurora.auditoria.TipoEvento;
import dev.aurora.campanhas.DebitosDosImoveis;
import dev.aurora.campanhas.model.CodigoDeBarras;
import dev.aurora.campanhas.model.DebitoDoImovel;
import dev.aurora.campanhas.model.ImportacaoDeDebitos;
import dev.aurora.campanhas.model.ImportacaoDeDebitos.Rejeicao;
import dev.aurora.campanhas.model.ImpressaoDeDebito;
import dev.aurora.campanhas.model.OrdemServico;
import dev.aurora.campanhas.model.PixCopiaECola;
import dev.aurora.campanhas.model.RecebedorPix;
import dev.aurora.campanhas.model.ResumoDeDebitos;
import dev.aurora.campanhas.repository.DebitoRepository;
import dev.aurora.campanhas.repository.DebitoRepository.NovaFatura;
import dev.aurora.campanhas.repository.EquipeRepository;
import dev.aurora.comum.RecursoNaoEncontradoException;
import dev.aurora.comum.RegraVioladaException;
import org.jspecify.annotations.Nullable;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Débitos dos imóveis cortados (ADR 0054): importação do arquivo da concessionária,
 * débito no pacote do dia do app e registro das impressões. O nome do titular é cifrado
 * na entrada e decifrado só para o pacote; não vai para logs nem para a trilha.
 */
@Service
public class DebitoService implements DebitosDosImoveis {

	static final int MAXIMO_DE_LINHAS = 500_000;

	static final int MAXIMO_DE_FATURAS = 120;

	static final int REJEICOES_MOSTRADAS = 100;

	private static final DateTimeFormatter DATA_BR = DateTimeFormatter.ofPattern("dd/MM/uuuu");

	private static final DateTimeFormatter MES_BR = DateTimeFormatter.ofPattern("MM/uuuu");

	private final DebitoRepository debitos;

	private final EquipeRepository equipes;

	private final DispositivoService dispositivos;

	private final CifraDeContatos cifra;

	private final Auditoria auditoria;

	private final Clock relogio;

	DebitoService(DebitoRepository debitos, EquipeRepository equipes, DispositivoService dispositivos,
			CifraDeContatos cifra, Auditoria auditoria, Clock relogio) {
		this.debitos = debitos;
		this.equipes = equipes;
		this.dispositivos = dispositivos;
		this.cifra = cifra;
		this.auditoria = auditoria;
		this.relogio = relogio;
	}

	@Transactional(readOnly = true)
	public ResumoDeDebitos resumo() {
		return debitos.resumo();
	}

	private record Linha(int numero, String matricula, String nome, NovaFatura fatura,
			@Nullable PixCopiaECola pixLido) {
	}

	/**
	 * CSV {@code matricula;nome_titular;referencia;vencimento;valor;codigo_barras;pix},
	 * uma linha por fatura. Substitui a posição dos imóveis do escopo.
	 */
	@Transactional
	public ImportacaoDeDebitos importar(InputStream arquivo) {
		var lidas = new ArrayList<Linha>();
		var rejeicoes = new ArrayList<Rejeicao>();
		var recusadas = new HashSet<String>();
		int rejeitadas = 0;
		int deDados = 0;
		try (var leitor = new BufferedReader(new InputStreamReader(arquivo, StandardCharsets.UTF_8))) {
			String texto;
			int numero = 0;
			while ((texto = leitor.readLine()) != null) {
				numero++;
				if (numero > MAXIMO_DE_LINHAS) {
					throw new RegraVioladaException("O arquivo passa de " + MAXIMO_DE_LINHAS + " linhas.");
				}
				var linha = texto.strip().replace("﻿", "");
				if (linha.isEmpty() || (numero == 1 && linha.toLowerCase().startsWith("matricula"))) {
					continue;
				}
				deDados++;
				var partes = linha.split(";", -1);
				var matricula = partes[0].strip();
				try {
					lidas.add(ler(numero, partes));
				}
				catch (IllegalArgumentException erro) {
					rejeitadas++;
					if (!matricula.isEmpty()) {
						recusadas.add(matricula);
					}
					adicionar(rejeicoes, numero, erro.getMessage());
				}
			}
		}
		catch (IOException erro) {
			throw new RegraVioladaException("Não deu para ler o arquivo.");
		}

		var matriculas = lidas.stream().map(Linha::matricula).distinct().toList();
		var comEndereco = debitos.comEndereco(matriculas);
		var recebedores = debitos.recebedoresDosImoveis(matriculas);
		var porMatricula = new LinkedHashMap<String, List<Linha>>();
		for (var l : lidas) {
			var motivo = conferir(l, comEndereco, recebedores, porMatricula.get(l.matricula()));
			if (motivo != null) {
				rejeitadas++;
				recusadas.add(l.matricula());
				adicionar(rejeicoes, l.numero(), motivo);
				continue;
			}
			porMatricula.computeIfAbsent(l.matricula(), k -> new ArrayList<>()).add(l);
		}
		// Matrícula com linha recusada fica fora inteira: débito incompleto
		// não vai para o comprovante.
		recusadas.forEach(porMatricula::remove);
		rejeicoes.sort(java.util.Comparator.comparingInt(Rejeicao::linha));
		if (porMatricula.isEmpty()) {
			throw new RegraVioladaException(rejeitadas == 0 ? "O arquivo não tem débitos."
					: "Nenhuma linha válida: a posição anterior foi mantida. Primeira recusa: linha "
							+ rejeicoes.getFirst().linha() + ", " + rejeicoes.getFirst().motivo());
		}

		var anteriores = debitos.apagarPosicao();
		var usuario = OrdemServicoService.usuario();
		var importacao = UUID.randomUUID();
		int faturas = porMatricula.values().stream().mapToInt(List::size).sum();
		var total = porMatricula.values()
			.stream()
			.flatMap(List::stream)
			.map(l -> l.fatura().valor())
			.reduce(BigDecimal.ZERO, BigDecimal::add);
		debitos.registrarImportacao(new DebitoRepository.NovaImportacao(importacao, usuario, deDados,
				porMatricula.size(), faturas, rejeitadas, total));
		porMatricula.forEach((matricula, linhas) -> debitos.gravarDebito(importacao, matricula,
				cifra.cifrar(linhas.getFirst().nome()),
				linhas.stream().map(l -> l.fatura().valor()).reduce(BigDecimal.ZERO, BigDecimal::add),
				linhas.stream().map(Linha::fatura).toList()));
		int substituidos = (int) anteriores.stream().filter(m -> !porMatricula.containsKey(m)).count();

		var detalhes = new LinkedHashMap<String, @Nullable Object>();
		detalhes.put("imoveis", porMatricula.size());
		detalhes.put("faturas", faturas);
		detalhes.put("total", total);
		detalhes.put("substituidos", substituidos);
		detalhes.put("rejeitadas", rejeitadas);
		auditoria.registrar(TipoEvento.DEBITOS_IMPORTADOS, "debitos/" + importacao, detalhes);
		return new ImportacaoDeDebitos(deDados, porMatricula.size(), faturas, total, substituidos, rejeitadas,
				rejeicoes);
	}

	/** Lê uma linha; as conferências que dependem do banco ficam para depois. */
	private static Linha ler(int numero, String[] partes) {
		if (partes.length < 6 || partes.length > 7) {
			throw new IllegalArgumentException(
					"Use 7 colunas: matricula;nome_titular;referencia;vencimento;valor;codigo_barras;pix (o Pix pode ficar em branco).");
		}
		var matricula = partes[0].strip();
		var nome = partes[1].strip().replaceAll("\\s+", " ");
		if (matricula.isEmpty() || matricula.length() > 30) {
			throw new IllegalArgumentException("Matrícula vazia ou longa demais.");
		}
		if (nome.isEmpty() || nome.length() > 120) {
			throw new IllegalArgumentException("Nome do titular vazio ou com mais de 120 caracteres.");
		}
		var referencia = referencia(partes[2].strip());
		var vencimento = data(partes[3].strip());
		var valor = valor(partes[4].strip());
		var codigo = CodigoDeBarras.ler(partes[5]);
		if (codigo.valor() != null && codigo.valor().compareTo(valor) != 0) {
			throw new IllegalArgumentException(
					"O valor do código de barras (" + codigo.valor() + ") não é o valor da fatura (" + valor + ").");
		}
		PixCopiaECola pix = null;
		var pixBruto = partes.length == 7 ? partes[6].strip() : "";
		if (!pixBruto.isEmpty()) {
			pix = PixCopiaECola.ler(pixBruto);
			if (pix.valor() != null && pix.valor().compareTo(valor) != 0) {
				throw new IllegalArgumentException(
						"O valor do Pix (" + pix.valor() + ") não é o valor da fatura (" + valor + ").");
			}
		}
		return new Linha(numero, matricula, nome,
				new NovaFatura(referencia, vencimento, valor, codigo.codigo(), pix == null ? null : pix.texto()), pix);
	}

	/** Conferências com o banco e com as linhas já aceitas da mesma matrícula. */
	private static @Nullable String conferir(Linha l, Collection<String> comEndereco,
			Map<String, RecebedorPix> recebedores, @Nullable List<Linha> daMatricula) {
		if (!comEndereco.contains(l.matricula())) {
			return "Imóvel sem endereço importado (ou fora da sua área).";
		}
		var pix = l.pixLido();
		if (pix != null) {
			var recebedor = recebedores.get(l.matricula());
			if (recebedor == null) {
				return "Pix sem chave recebedora cadastrada para a unidade do imóvel: cadastre-a antes de importar.";
			}
			if (pix.chave() != null && !recebedor.ehAChave(pix.chave())) {
				return "A chave do Pix não é a chave recebedora cadastrada (" + recebedor.unidadeNome() + ").";
			}
			if (pix.chave() == null) {
				var psp = recebedor.dominioPsp();
				if (psp == null) {
					return "Pix dinâmico sem o domínio do PSP cadastrado no recebedor.";
				}
				if (!pix.doPsp(psp)) {
					return "O Pix dinâmico não é do PSP cadastrado (" + psp + ").";
				}
			}
		}
		if (daMatricula != null) {
			if (!daMatricula.getFirst().nome().equalsIgnoreCase(l.nome())) {
				return "Nome do titular diferente do das outras faturas da matrícula.";
			}
			if (daMatricula.size() >= MAXIMO_DE_FATURAS) {
				return "Mais de " + MAXIMO_DE_FATURAS + " faturas na mesma matrícula.";
			}
			if (daMatricula.stream().anyMatch(o -> o.fatura().codigoBarras().equals(l.fatura().codigoBarras()))) {
				return "Código de barras repetido na mesma matrícula.";
			}
		}
		return null;
	}

	private static YearMonth referencia(String texto) {
		try {
			return texto.contains("/") ? YearMonth.parse(texto, MES_BR) : YearMonth.parse(texto);
		}
		catch (DateTimeParseException erro) {
			throw new IllegalArgumentException("Referência inválida: use MM/AAAA.");
		}
	}

	private static LocalDate data(String texto) {
		try {
			return texto.contains("/") ? LocalDate.parse(texto, DATA_BR) : LocalDate.parse(texto);
		}
		catch (DateTimeParseException erro) {
			throw new IllegalArgumentException("Vencimento inválido: use DD/MM/AAAA.");
		}
	}

	/** {@code 1.234,56}, {@code 1234,56} ou {@code 1234.56}. */
	static BigDecimal valor(String texto) {
		var normal = texto.contains(",") ? texto.replace(".", "").replace(",", ".") : texto;
		try {
			var valor = new BigDecimal(normal);
			if (valor.signum() <= 0 || valor.scale() > 2 || valor.compareTo(new BigDecimal("9999999999.99")) > 0) {
				throw new IllegalArgumentException("Valor inválido: maior que zero e com até 2 casas.");
			}
			return valor.setScale(2);
		}
		catch (NumberFormatException erro) {
			throw new IllegalArgumentException("Valor inválido: use 1234,56.");
		}
	}

	private static void adicionar(List<Rejeicao> rejeicoes, int linha, @Nullable String motivo) {
		if (rejeicoes.size() < REJEICOES_MOSTRADAS) {
			rejeicoes.add(new Rejeicao(linha, motivo == null ? "Linha inválida." : motivo));
		}
	}

	/**
	 * Débitos das OS do pacote, só das que já passaram por {@link DadosPessoaisDasOrdens}
	 * com a matrícula visível (sem {@code dados_pessoais:ler} ela vem mascarada e não
	 * confere). Fatura sem Pix ganha um estático com a chave cadastrada.
	 */
	Map<UUID, DebitoDoImovel> paraOPacote(List<OrdemServico> ordens) {
		var resultado = new HashMap<UUID, DebitoDoImovel>();
		var guardados = debitos.debitosDasOrdens(ordens.stream().map(OrdemServico::id).toList());
		if (guardados.isEmpty()) {
			return resultado;
		}
		var visiveis = ordens.stream()
			.filter(o -> guardados.containsKey(o.id()) && guardados.get(o.id()).matricula().equals(o.matricula()))
			.toList();
		var recebedores = debitos
			.recebedoresDosImoveis(visiveis.stream().map(o -> guardados.get(o.id()).matricula()).distinct().toList());
		var impressos = debitos.ultimasImpressoes(visiveis.stream().map(OrdemServico::id).toList());
		for (var o : visiveis) {
			var d = guardados.get(o.id());
			var recebedor = recebedores.get(d.matricula());
			resultado.put(o.id(), montar(d, recebedor, impressos.get(o.id())));
		}
		return resultado;
	}

	/**
	 * Momento da última importação, em milissegundos (0 sem nenhuma): versão do pacote.
	 */
	long ultimaImportacao() {
		return debitos.ultimaImportacao().map(Instant::toEpochMilli).orElse(0L);
	}

	@Override
	@Transactional(readOnly = true)
	public Optional<DebitosDosImoveis.Debito> daMatricula(String matricula) {
		return debitos.debitoDaMatricula(matricula)
			.map(d -> new DebitosDosImoveis.Debito(cifra.decifrar(d.nomeCifrado()), d.total(), d.posicaoEm(),
					d.faturas()
						.stream()
						.map(f -> new DebitosDosImoveis.Fatura(f.referencia(), f.vencimento(), f.valor()))
						.toList(),
					debitos.impressoesDaMatricula(matricula)));
	}

	private DebitoDoImovel montar(DebitoRepository.DebitoGuardado d, @Nullable RecebedorPix recebedor,
			@Nullable Instant impressoEm) {
		var faturas = d.faturas().stream().map(f -> {
			var pix = f.pix();
			if (pix == null && recebedor != null) {
				pix = PixCopiaECola
					.gerar(recebedor.chave(), recebedor.nome(), recebedor.cidade(), f.valor(),
							"AUR" + d.matricula() + f.referencia().toString())
					.texto();
			}
			var codigo = CodigoDeBarras.ler(f.codigoBarras());
			return new DebitoDoImovel.Fatura(f.referencia(), f.vencimento(), f.valor(), f.codigoBarras(),
					codigo.linhaDigitavel(), pix);
		}).toList();
		return new DebitoDoImovel(d.matricula(), cifra.decifrar(d.nomeCifrado()), d.total(), d.posicaoEm(),
				recebedor == null ? null : recebedor.nome(), faturas, impressoEm);
	}

	/**
	 * O agente imprimiu o débito (vem pela fila do app, idempotente pelo id do celular).
	 * Vale para OS de imóvel de uma das equipes da pessoa, com ou sem jornada aberta.
	 */
	@Transactional
	public ImpressaoDeDebito registrarImpressao(@Nullable UUID dispositivoId, UUID id, UUID os, BigDecimal total,
			int faturas, Instant ocorridoEm) {
		var jaRecebida = debitos.impressao(id);
		if (jaRecebida.isPresent()) {
			return jaRecebida.get();
		}
		var dispositivo = dispositivos.exigir(dispositivoId, true);
		var ordem = debitos.ordem(os).orElseThrow(RecursoNaoEncontradoException::new);
		var usuario = OrdemServicoService.usuario();
		if (ordem.equipeId() == null || !equipes.equipesDe(usuario).contains(ordem.equipeId())) {
			throw new RegraVioladaException("Esta OS não é de uma equipe sua.");
		}
		if (!"IMOVEL".equals(ordem.alvo())) {
			throw new RegraVioladaException("Débito é impresso só em OS de imóvel.");
		}
		if (total.signum() <= 0 || total.scale() > 2 || faturas < 1 || faturas > MAXIMO_DE_FATURAS) {
			throw new RegraVioladaException("Total ou quantidade de faturas inválidos.");
		}
		var agora = relogio.instant();
		debitos.registrarImpressao(new DebitoRepository.NovaImpressao(id, os, usuario, dispositivo.id(), total, faturas,
				ocorridoEm.isAfter(agora) ? agora : ocorridoEm));
		var detalhes = new LinkedHashMap<String, @Nullable Object>();
		detalhes.put("total", total);
		detalhes.put("faturas", faturas);
		auditoria.registrar(TipoEvento.DEBITO_IMPRESSO, "ordem-de-servico/" + os, detalhes);
		return debitos.impressao(id).orElseThrow();
	}

	@Transactional(readOnly = true)
	public List<ImpressaoDeDebito> impressoesDaOrdem(UUID os) {
		debitos.ordem(os).orElseThrow(RecursoNaoEncontradoException::new);
		return debitos.impressoesDaOrdem(os);
	}

}
