package dev.aurora.campanhas.repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import dev.aurora.campanhas.model.ImpressaoDeDebito;
import dev.aurora.campanhas.model.RecebedorPix;
import dev.aurora.campanhas.model.ResumoDeDebitos;
import org.jspecify.annotations.Nullable;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Recebedores Pix, débitos dos imóveis e as impressões no campo (ADR 0054). O nome do
 * titular entra e sai cifrado: quem decifra é o serviço.
 */
@Repository
public class DebitoRepository {

	private final JdbcClient jdbc;

	DebitoRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	// Recebedores

	private static final String RECEBEDOR = """
			SELECT r.unidade_id, u.nome AS unidade_nome, r.tipo_chave, r.chave, r.nome, r.cidade, r.dominio_psp,
			       r.atualizado_em
			  FROM recebedor_pix r JOIN unidade u ON u.id = r.unidade_id""";

	public List<RecebedorPix> recebedores() {
		return jdbc.sql(RECEBEDOR + " ORDER BY u.caminho").query(DebitoRepository::recebedor).list();
	}

	public Optional<RecebedorPix> recebedor(UUID unidade) {
		return jdbc.sql(RECEBEDOR + " WHERE r.unidade_id = :u")
			.param("u", unidade)
			.query(DebitoRepository::recebedor)
			.optional();
	}

	public void gravarRecebedor(UUID unidade, RecebedorPix.TipoChave tipo, String chave, String nome, String cidade,
			@Nullable String dominioPsp, UUID usuario) {
		jdbc.sql("""
				INSERT INTO recebedor_pix (tenant_id, unidade_id, tipo_chave, chave, nome, cidade, dominio_psp,
				                           atualizado_por)
				VALUES (app_tenant(), :u, :tipo, :chave, :nome, :cidade, :psp, :por)
				ON CONFLICT (tenant_id, unidade_id) DO UPDATE
				   SET tipo_chave = EXCLUDED.tipo_chave, chave = EXCLUDED.chave, nome = EXCLUDED.nome,
				       cidade = EXCLUDED.cidade, dominio_psp = EXCLUDED.dominio_psp, atualizado_em = now(),
				       atualizado_por = EXCLUDED.atualizado_por""")
			.param("u", unidade)
			.param("tipo", tipo.name())
			.param("chave", chave)
			.param("nome", nome)
			.param("cidade", cidade)
			.param("psp", dominioPsp)
			.param("por", usuario)
			.update();
	}

	public boolean removerRecebedor(UUID unidade) {
		return jdbc.sql("DELETE FROM recebedor_pix WHERE unidade_id = :u").param("u", unidade).update() == 1;
	}

	/**
	 * Recebedor de cada matrícula: o da unidade do imóvel ou o da mais próxima acima.
	 */
	public Map<String, RecebedorPix> recebedoresDosImoveis(Collection<String> matriculas) {
		var mapa = new HashMap<String, RecebedorPix>();
		if (matriculas.isEmpty()) {
			return mapa;
		}
		jdbc.sql("""
				SELECT DISTINCT ON (e.codigo_origem) e.codigo_origem, r.unidade_id, u.nome AS unidade_nome,
				       r.tipo_chave, r.chave, r.nome, r.cidade, r.dominio_psp, r.atualizado_em
				  FROM imovel_endereco e
				  JOIN unidade ui ON ui.id = e.unidade_id
				  JOIN unidade u ON ui.caminho <@ u.caminho
				  JOIN recebedor_pix r ON r.unidade_id = u.id
				 WHERE e.codigo_origem = ANY (CAST(:m AS text[]))
				 ORDER BY e.codigo_origem, nlevel(u.caminho) DESC""")
			.param("m", matriculas.toArray(String[]::new))
			.query((l, n) -> mapa.put(l.getString("codigo_origem"), recebedor(l, n)))
			.list();
		return mapa;
	}

	private static RecebedorPix recebedor(ResultSet l, int n) throws SQLException {
		return new RecebedorPix(l.getObject("unidade_id", UUID.class), l.getString("unidade_nome"),
				RecebedorPix.TipoChave.valueOf(l.getString("tipo_chave")), l.getString("chave"), l.getString("nome"),
				l.getString("cidade"), l.getString("dominio_psp"), l.getTimestamp("atualizado_em").toInstant());
	}

	// Importação

	/** Matrículas com endereço importado e visíveis no escopo. */
	public Set<String> comEndereco(Collection<String> matriculas) {
		if (matriculas.isEmpty()) {
			return Set.of();
		}
		return Set.copyOf(jdbc.sql("""
				SELECT codigo_origem FROM imovel_endereco WHERE codigo_origem = ANY (CAST(:m AS text[]))""")
			.param("m", matriculas.toArray(String[]::new))
			.query(String.class)
			.list());
	}

	/**
	 * Apaga a posição dos imóveis do escopo (as faturas vão junto).
	 * @return as matrículas que tinham débito
	 */
	public Set<String> apagarPosicao() {
		return Set.copyOf(jdbc.sql("DELETE FROM imovel_debito RETURNING codigo_origem").query(String.class).list());
	}

	public record NovaImportacao(UUID id, UUID usuario, int linhas, int imoveis, int faturas, int rejeitadas,
			BigDecimal total) {
	}

	public void registrarImportacao(NovaImportacao i) {
		jdbc.sql("""
				INSERT INTO importacao_debito (id, tenant_id, importado_por, linhas, imoveis, faturas, rejeitadas,
				                               total)
				VALUES (:id, app_tenant(), :por, :linhas, :imoveis, :faturas, :rejeitadas, :total)""")
			.param("id", i.id())
			.param("por", i.usuario())
			.param("linhas", i.linhas())
			.param("imoveis", i.imoveis())
			.param("faturas", i.faturas())
			.param("rejeitadas", i.rejeitadas())
			.param("total", i.total())
			.update();
	}

	public record NovaFatura(YearMonth referencia, LocalDate vencimento, BigDecimal valor, String codigoBarras,
			@Nullable String pix) {
	}

	public void gravarDebito(UUID importacao, String matricula, String nomeCifrado, BigDecimal total,
			List<NovaFatura> faturas) {
		jdbc.sql("""
				INSERT INTO imovel_debito (tenant_id, codigo_origem, importacao_id, nome_cifrado, total)
				VALUES (app_tenant(), :m, :i, :nome, :total)""")
			.param("m", matricula)
			.param("i", importacao)
			.param("nome", nomeCifrado)
			.param("total", total)
			.update();
		for (var f : faturas) {
			jdbc.sql("""
					INSERT INTO fatura_em_aberto (id, tenant_id, codigo_origem, referencia, vencimento, valor,
					                              codigo_barras, pix)
					VALUES (:id, app_tenant(), :m, :ref, :venc, :valor, :codigo, :pix)""")
				.param("id", UUID.randomUUID())
				.param("m", matricula)
				.param("ref", f.referencia().atDay(1))
				.param("venc", f.vencimento())
				.param("valor", f.valor())
				.param("codigo", f.codigoBarras())
				.param("pix", f.pix())
				.update();
		}
	}

	public ResumoDeDebitos resumo() {
		return jdbc.sql("""
				SELECT (SELECT count(*) FROM imovel_debito) AS imoveis,
				       (SELECT count(*) FROM fatura_em_aberto) AS faturas,
				       (SELECT coalesce(sum(total), 0) FROM imovel_debito) AS total,
				       (SELECT max(i.importado_em) FROM importacao_debito i) AS posicao""")
			.query((l, n) -> new ResumoDeDebitos(l.getLong("imoveis"), l.getLong("faturas"), l.getBigDecimal("total"),
					l.getTimestamp("posicao") == null ? null : l.getTimestamp("posicao").toInstant()))
			.single();
	}

	public Optional<Instant> ultimaImportacao() {
		return jdbc.sql("SELECT importado_em FROM importacao_debito ORDER BY importado_em DESC LIMIT 1")
			.query((l, n) -> l.getTimestamp(1).toInstant())
			.optional();
	}

	// Pacote do dia

	/** Débito de um imóvel, com o nome ainda cifrado. */
	public record DebitoGuardado(String matricula, String nomeCifrado, BigDecimal total, Instant posicaoEm,
			List<FaturaGuardada> faturas) {
	}

	public record FaturaGuardada(YearMonth referencia, LocalDate vencimento, BigDecimal valor, String codigoBarras,
			@Nullable String pix) {
	}

	/** Débitos dos imóveis das OS, pela OS. */
	public Map<UUID, DebitoGuardado> debitosDasOrdens(Collection<UUID> ordens) {
		var resultado = new HashMap<UUID, DebitoGuardado>();
		if (ordens.isEmpty()) {
			return resultado;
		}
		record Linha(UUID os, String matricula, String nome, BigDecimal total, Instant posicao) {
		}
		var linhas = jdbc.sql("""
				SELECT o.id, d.codigo_origem, d.nome_cifrado, d.total, i.importado_em
				  FROM ordem_servico o
				  JOIN imovel_debito d ON d.tenant_id = o.tenant_id AND d.codigo_origem = o.codigo_origem
				  JOIN importacao_debito i ON i.id = d.importacao_id
				 WHERE o.alvo = 'IMOVEL' AND o.id = ANY (CAST(:ids AS uuid[]))""")
			.param("ids", ordens.toArray(UUID[]::new))
			.query((l, n) -> new Linha(l.getObject("id", UUID.class), l.getString("codigo_origem"),
					l.getString("nome_cifrado"), l.getBigDecimal("total"), l.getTimestamp("importado_em").toInstant()))
			.list();
		if (linhas.isEmpty()) {
			return resultado;
		}
		var faturas = new HashMap<String, List<FaturaGuardada>>();
		jdbc.sql("""
				SELECT codigo_origem, referencia, vencimento, valor, codigo_barras, pix FROM fatura_em_aberto
				 WHERE codigo_origem = ANY (CAST(:m AS text[]))
				 ORDER BY codigo_origem, vencimento, referencia""")
			.param("m", linhas.stream().map(Linha::matricula).distinct().toArray(String[]::new))
			.query((l, n) -> faturas.computeIfAbsent(l.getString("codigo_origem"), k -> new ArrayList<>())
				.add(new FaturaGuardada(YearMonth.from(l.getObject("referencia", LocalDate.class)),
						l.getObject("vencimento", LocalDate.class), l.getBigDecimal("valor"),
						l.getString("codigo_barras"), l.getString("pix"))))
			.list();
		for (var l : linhas) {
			resultado.put(l.os(), new DebitoGuardado(l.matricula(), l.nome(), l.total(), l.posicao(),
					faturas.getOrDefault(l.matricula(), List.of())));
		}
		return resultado;
	}

	/** Débito de uma matrícula (relatório do titular). */
	public Optional<DebitoGuardado> debitoDaMatricula(String matricula) {
		return jdbc.sql("""
				SELECT d.codigo_origem, d.nome_cifrado, d.total, i.importado_em
				  FROM imovel_debito d JOIN importacao_debito i ON i.id = d.importacao_id
				 WHERE d.codigo_origem = :m""")
			.param("m", matricula)
			.query((l, n) -> new DebitoGuardado(l.getString("codigo_origem"), l.getString("nome_cifrado"),
					l.getBigDecimal("total"), l.getTimestamp("importado_em").toInstant(), List.of()))
			.optional()
			.map(d -> new DebitoGuardado(d.matricula(), d.nomeCifrado(), d.total(), d.posicaoEm(),
					jdbc.sql("""
							SELECT referencia, vencimento, valor, codigo_barras, pix FROM fatura_em_aberto
							 WHERE codigo_origem = :m ORDER BY vencimento, referencia""")
						.param("m", matricula)
						.query((l, n) -> new FaturaGuardada(YearMonth.from(l.getObject("referencia", LocalDate.class)),
								l.getObject("vencimento", LocalDate.class), l.getBigDecimal("valor"),
								l.getString("codigo_barras"), l.getString("pix")))
						.list()));
	}

	// Impressões

	/** OS para a impressão: alvo, matrícula e equipe. */
	public record OrdemParaImpressao(UUID id, String alvo, @Nullable String matricula, @Nullable UUID equipeId) {
	}

	public Optional<OrdemParaImpressao> ordem(UUID os) {
		return jdbc.sql("SELECT id, alvo, codigo_origem, equipe_id FROM ordem_servico WHERE id = :os")
			.param("os", os)
			.query((l, n) -> new OrdemParaImpressao(l.getObject("id", UUID.class), l.getString("alvo"),
					l.getString("codigo_origem"), l.getObject("equipe_id", UUID.class)))
			.optional();
	}

	public record NovaImpressao(UUID id, UUID os, UUID usuario, UUID dispositivo, BigDecimal total, int faturas,
			Instant ocorridoEm) {
	}

	public void registrarImpressao(NovaImpressao i) {
		jdbc.sql("""
				INSERT INTO impressao_de_debito (id, tenant_id, os_id, usuario_id, dispositivo_id, total, faturas,
				                                 ocorrido_em)
				VALUES (:id, app_tenant(), :os, :usuario, :dispositivo, :total, :faturas, :ocorrido)""")
			.param("id", i.id())
			.param("os", i.os())
			.param("usuario", i.usuario())
			.param("dispositivo", i.dispositivo())
			.param("total", i.total())
			.param("faturas", i.faturas())
			.param("ocorrido", Timestamp.from(i.ocorridoEm()))
			.update();
	}

	private static final String IMPRESSAO = """
			SELECT p.id, p.os_id, u.nome AS usuario_nome, p.total, p.faturas, p.ocorrido_em
			  FROM impressao_de_debito p JOIN usuario u ON u.id = p.usuario_id""";

	public Optional<ImpressaoDeDebito> impressao(UUID id) {
		return jdbc.sql(IMPRESSAO + " WHERE p.id = :id").param("id", id).query(DebitoRepository::impressao).optional();
	}

	public List<ImpressaoDeDebito> impressoesDaOrdem(UUID os) {
		return jdbc.sql(IMPRESSAO + " WHERE p.os_id = :os ORDER BY p.ocorrido_em DESC")
			.param("os", os)
			.query(DebitoRepository::impressao)
			.list();
	}

	/** Impressões feitas nas OS da matrícula (relatório do titular). */
	public int impressoesDaMatricula(String matricula) {
		return jdbc.sql("""
				SELECT count(*) FROM impressao_de_debito p JOIN ordem_servico o ON o.id = p.os_id
				 WHERE o.codigo_origem = :m""").param("m", matricula).query(Integer.class).single();
	}

	/** Última impressão de cada OS. */
	public Map<UUID, Instant> ultimasImpressoes(Collection<UUID> ordens) {
		var mapa = new HashMap<UUID, Instant>();
		if (ordens.isEmpty()) {
			return mapa;
		}
		jdbc.sql("""
				SELECT os_id, max(ocorrido_em) AS ultima FROM impressao_de_debito
				 WHERE os_id = ANY (CAST(:ids AS uuid[])) GROUP BY os_id""")
			.param("ids", ordens.toArray(UUID[]::new))
			.query((l, n) -> mapa.put(l.getObject("os_id", UUID.class), l.getTimestamp("ultima").toInstant()))
			.list();
		return mapa;
	}

	private static ImpressaoDeDebito impressao(ResultSet l, int n) throws SQLException {
		return new ImpressaoDeDebito(l.getObject("id", UUID.class), l.getObject("os_id", UUID.class),
				l.getString("usuario_nome"), l.getBigDecimal("total"), l.getInt("faturas"),
				l.getTimestamp("ocorrido_em").toInstant());
	}

}
