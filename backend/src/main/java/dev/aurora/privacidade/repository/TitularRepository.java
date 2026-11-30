package dev.aurora.privacidade.repository;

import java.time.YearMonth;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import dev.aurora.privacidade.model.RelatorioDoTitular.AvisoDeChegada;
import dev.aurora.privacidade.model.RelatorioDoTitular.ConteudoDaFoto;
import dev.aurora.privacidade.model.RelatorioDoTitular.Contato;
import dev.aurora.privacidade.model.RelatorioDoTitular.Endereco;
import dev.aurora.privacidade.model.RelatorioDoTitular.Foto;
import dev.aurora.privacidade.model.RelatorioDoTitular.Localizacao;
import dev.aurora.privacidade.model.RelatorioDoTitular.OrdemDeServico;
import dev.aurora.privacidade.model.RelatorioDoTitular.SituacaoMensal;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Dados de uma matrícula nas tabelas que a guardam. O RLS limita ao tenant e ao escopo de
 * quem consulta; todas as consultas usam índices que começam por (tenant_id,
 * codigo_origem).
 */
@Repository
public class TitularRepository {

	private final JdbcClient jdbc;

	TitularRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	public List<SituacaoMensal> situacoes(String matricula) {
		return jdbc.sql("""
				SELECT s.competencia, s.situacao, s.motivo_corte, s.unidade_id, u.nome AS unidade_nome,
				       f.nome AS fonte, s.atualizado_em
				  FROM imovel_situacao_mensal s
				  JOIN unidade u ON u.id = s.unidade_id
				  JOIN fonte_dados f ON f.id = s.fonte_dados_id
				 WHERE s.tenant_id = app_tenant() AND s.codigo_origem = ?
				 ORDER BY s.competencia""")
			.param(matricula)
			.query((r, n) -> new SituacaoMensal(YearMonth.from(r.getDate("competencia").toLocalDate()),
					r.getString("situacao"), r.getString("motivo_corte"), r.getObject("unidade_id", UUID.class),
					r.getString("unidade_nome"), r.getString("fonte"), r.getTimestamp("atualizado_em").toInstant()))
			.list();
	}

	public Optional<Localizacao> localizacao(String matricula) {
		return jdbc.sql("""
				SELECT ST_X(l.geom) AS lon, ST_Y(l.geom) AS lat, l.origem, l.precisao, l.unidade_id,
				       u.nome AS unidade_nome, l.atualizado_em
				  FROM imovel_localizacao l
				  JOIN unidade u ON u.id = l.unidade_id
				 WHERE l.tenant_id = app_tenant() AND l.codigo_origem = ?""")
			.param(matricula)
			.query((r, n) -> new Localizacao(r.getDouble("lon"), r.getDouble("lat"), r.getString("origem"),
					r.getString("precisao"), r.getObject("unidade_id", UUID.class), r.getString("unidade_nome"),
					r.getTimestamp("atualizado_em").toInstant()))
			.optional();
	}

	public List<OrdemDeServico> ordens(String matricula) {
		return jdbc.sql("""
				SELECT o.id, o.numero, c.nome AS campanha, v.nome AS servico, o.status, o.prazo_em,
				       e.nome AS equipe, mo.nome AS motivo,
				       o.observacao, o.resultado_em, o.criada_em
				  FROM ordem_servico o
				  JOIN servico_versao v ON v.id = o.servico_versao_id
				  LEFT JOIN campanha c ON c.id = o.campanha_id
				  LEFT JOIN motivo mo ON mo.id = o.motivo_id
				  LEFT JOIN equipe e ON e.id = o.equipe_id
				 WHERE o.tenant_id = app_tenant() AND o.codigo_origem = ?
				 ORDER BY o.criada_em""").param(matricula).query((r, n) -> {
			var resultado = r.getTimestamp("resultado_em");
			return new OrdemDeServico(r.getObject("id", UUID.class), r.getLong("numero"), r.getString("campanha"),
					r.getString("servico"), r.getString("status"), r.getTimestamp("prazo_em").toInstant(),
					r.getString("equipe"), r.getString("motivo"), r.getString("observacao"),
					resultado == null ? null : resultado.toInstant(), r.getTimestamp("criada_em").toInstant(),
					List.of());
		}).list();
	}

	public Optional<Endereco> endereco(String matricula) {
		return jdbc.sql("""
				SELECT l.tipo, l.nome, l.bairro, e.numero, e.complemento, u.nome AS unidade_nome, e.atualizado_em
				  FROM imovel_endereco e
				  JOIN logradouro l ON l.id = e.logradouro_id
				  JOIN unidade u ON u.id = e.unidade_id
				 WHERE e.tenant_id = app_tenant() AND e.codigo_origem = ?""")
			.param(matricula)
			.query((r, n) -> new Endereco(r.getString("tipo"), r.getString("nome"), r.getString("bairro"),
					r.getString("numero"), r.getString("complemento"), r.getString("unidade_nome"),
					r.getTimestamp("atualizado_em").toInstant()))
			.optional();
	}

	/** Só o final: o número cifrado não sai daqui (ADR 0052). */
	public Optional<Contato> contato(String matricula) {
		return jdbc.sql("""
				SELECT c.final_telefone, c.atualizado_em
				  FROM imovel_contato c
				 WHERE c.tenant_id = app_tenant() AND c.codigo_origem = ?""")
			.param(matricula)
			.query((r, n) -> new Contato(r.getString("final_telefone"), r.getTimestamp("atualizado_em").toInstant()))
			.optional();
	}

	/** Fotos recebidas por inteiro das OS da matrícula. */
	public List<Foto> fotos(String matricula) {
		return jdbc.sql("""
				SELECT a.id, a.os_id, a.parametro, a.tipo_midia, a.tamanho, a.criado_em
				  FROM os_anexo a
				  JOIN ordem_servico o ON o.id = a.os_id
				 WHERE o.tenant_id = app_tenant() AND o.codigo_origem = ? AND a.situacao = 'DISPONIVEL'
				 ORDER BY a.criado_em""")
			.param(matricula)
			.query((r, n) -> new Foto(r.getObject("id", UUID.class), r.getObject("os_id", UUID.class),
					r.getString("parametro"), r.getString("tipo_midia"), r.getInt("tamanho"),
					r.getTimestamp("criado_em").toInstant()))
			.list();
	}

	public List<AvisoDeChegada> avisosDeChegada(String matricula) {
		return jdbc.sql("""
				SELECT o.numero, a.situacao, a.final_telefone, a.minutos, a.ocorrido_em
				  FROM aviso_de_chegada a
				  JOIN ordem_servico o ON o.id = a.os_id
				 WHERE o.tenant_id = app_tenant() AND o.codigo_origem = ?
				 ORDER BY a.ocorrido_em""")
			.param(matricula)
			.query((r, n) -> new AvisoDeChegada(r.getLong("numero"), r.getString("situacao"),
					r.getString("final_telefone"), r.getInt("minutos"), r.getTimestamp("ocorrido_em").toInstant()))
			.list();
	}

	/** A foto, só se for de uma OS da matrícula informada e estiver completa. */
	public Optional<ConteudoDaFoto> conteudoDaFoto(String matricula, UUID foto) {
		return jdbc.sql("""
				SELECT a.tipo_midia, a.conteudo
				  FROM os_anexo a
				  JOIN ordem_servico o ON o.id = a.os_id
				 WHERE o.tenant_id = app_tenant() AND o.codigo_origem = ? AND a.id = ? AND a.situacao = 'DISPONIVEL'""")
			.params(matricula, foto)
			.query((r, n) -> new ConteudoDaFoto(r.getString("tipo_midia"), r.getBytes("conteudo")))
			.optional();
	}

}
