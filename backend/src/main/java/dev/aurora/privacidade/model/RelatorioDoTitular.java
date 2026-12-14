package dev.aurora.privacidade.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

/**
 * Tudo o que a Aurora guarda de uma matrícula no escopo de quem consulta (ADR 0041). O
 * nome só existe quando o imóvel tem débito importado (ADR 0054; exceção à RN-09) e
 * aparece aqui, decifrado. O celular do morador aparece só pelos 4 últimos dígitos: o
 * número inteiro fica cifrado e só sai para o provedor de SMS (ADR 0052).
 */
public record RelatorioDoTitular(String matricula, String protocolo, Instant emitidoEm, List<SituacaoMensal> situacoes,
		@Nullable Localizacao localizacao, @Nullable Endereco endereco, @Nullable Contato contato,
		List<OrdemDeServico> ordens, List<AvisoDeChegada> avisosDeChegada, @Nullable Debito debito) {

	public boolean encontrado() {
		return !situacoes.isEmpty() || localizacao != null || endereco != null || contato != null || !ordens.isEmpty()
				|| !avisosDeChegada.isEmpty() || debito != null;
	}

	public int fotos() {
		return ordens.stream().mapToInt(o -> o.fotos().size()).sum();
	}

	/** Situação do imóvel numa competência, como veio do sistema comercial. */
	public record SituacaoMensal(YearMonth competencia, String situacao, @Nullable String motivoCorte, UUID unidadeId,
			String unidadeNome, String fonte, Instant atualizadoEm) {
	}

	/** Ponto do imóvel no mapa. */
	public record Localizacao(double longitude, double latitude, String origem, String precisao, UUID unidadeId,
			String unidadeNome, Instant atualizadoEm) {
	}

	/** Endereço do imóvel, do cadastro de logradouros da concessionária (ADR 0043). */
	public record Endereco(@Nullable String tipo, String logradouro, @Nullable String bairro, @Nullable String numero,
			@Nullable String complemento, String unidadeNome, Instant atualizadoEm) {
	}

	/** Celular do morador para o "Estou chegando" (ADR 0052), só o final. */
	public record Contato(String finalTelefone, Instant atualizadoEm) {
	}

	/** Ordem de serviço do imóvel (ADR 0044), com o que a equipe registrou. */
	public record OrdemDeServico(UUID id, long numero, @Nullable String campanha, String servico, String status,
			Instant prazo, @Nullable String equipe, @Nullable String motivo, @Nullable String observacao,
			@Nullable Instant resultadoEm, Instant criadaEm, List<Foto> fotos) {

		public OrdemDeServico comFotos(List<Foto> fotos) {
			return new OrdemDeServico(id, numero, campanha, servico, status, prazo, equipe, motivo, observacao,
					resultadoEm, criadaEm, fotos);
		}
	}

	/** Foto tirada no imóvel durante a OS (recebida por inteiro). */
	public record Foto(UUID id, UUID ordemId, @Nullable String parametro, String tipoMidia, int tamanho,
			Instant tiradaEm) {
	}

	/** SMS "Estou chegando" mandado (ou registrado) para o celular do morador. */
	public record AvisoDeChegada(long numeroDaOrdem, String situacao, String finalTelefone, int minutos,
			Instant ocorridoEm) {
	}

	/**
	 * Débito do imóvel cortado (ADR 0054), como veio da concessionária, e quantas vezes
	 * foi impresso no campo.
	 */
	public record Debito(String nomeTitular, BigDecimal total, Instant posicaoEm, List<Fatura> faturas,
			int impressoes) {

		public Debito {
			faturas = List.copyOf(faturas);
		}

	}

	public record Fatura(YearMonth referencia, LocalDate vencimento, BigDecimal valor) {
	}

	/** Conteúdo de uma foto, para entregar ao titular. */
	public record ConteudoDaFoto(String tipoMidia, byte[] conteudo) {
	}

}
