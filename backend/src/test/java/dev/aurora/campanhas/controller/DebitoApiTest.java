package dev.aurora.campanhas.controller;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.UUID;

import dev.aurora.BancoDeTeste;
import dev.aurora.DadosDeTeste;
import dev.aurora.DadosDeTeste.Tenant;
import dev.aurora.TestcontainersConfiguration;
import dev.aurora.campanhas.model.PixCopiaECola;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Débitos dos imóveis cortados (ADR 0054): chave Pix recebedora, importação conferindo
 * código de barras e Pix, débito no pacote do app (só com {@code dados_pessoais:ler}),
 * impressão pela fila, substituição da posição e o relatório do titular. O nome do
 * titular não aparece nas respostas da web, no banco em claro nem na trilha.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class DebitoApiTest {

	private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");

	private static final String CELULAR = "X-Aurora-Dispositivo";

	private static final String CNPJ = "11222333000181";

	/** Arrecadação de R$ 123,45 (identificador 6, módulo 10). */
	private static final String ARRECADACAO_123_45 = "82680000001234500012026110000000001234567000";

	/** Arrecadação de R$ 98,70 (identificador 8, módulo 11), pela linha digitável. */
	private static final String ARRECADACAO_98_70 = "828600000002987000010009000000000000000000000000";

	/** Boleto de R$ 150,75. */
	private static final String BOLETO_150_75 = "00190.00009 02026.110011 23456.789017 3 12340000015075";

	/** Pix dinâmico de R$ 123,45 emitido em pix.banco.com.br. */
	private static final String DINAMICO = "00020101021226820014br.gov.bcb.pix2560pix.banco.com.br/qr/v2/cobv/"
			+ "9d36b84fc70b478fb95c12729b90ca255204000053039865406123.455802BR5913SANEAMENTO SA6007LIMEIRA"
			+ "62070503***63041B83";

	private static Tenant t;

	private static UUID agente;

	private static UUID agenteSemDados;

	@Autowired
	MockMvc mvc;

	@Autowired
	JsonMapper json;

	@BeforeAll
	static void dados() throws Exception {
		t = DadosDeTeste.criarTenant("Débitos");
		DadosDeTeste.criarHistoricoDeImoveis(t);
		DadosDeTeste.semearCatalogo(t);
		DadosDeTeste.criarUsuario(t, "sub-admin-db", "admin@db.teste", t.grupo());
		var gestor = DadosDeTeste.criarPerfil(t, "Gestor de serviços", "os:programar", "debito:importar",
				"dados_pessoais:ler");
		DadosDeTeste.criarUsuario(t, "sub-gestor-db", "gestor@db.teste", t.concessao(), gestor);
		var campo = DadosDeTeste.criarPerfil(t, "Campo", "os:executar", "dados_pessoais:ler");
		agente = DadosDeTeste.criarUsuario(t, "sub-agente-db", "agente@db.teste", t.cidadeA(), campo);
		var campoSemDados = DadosDeTeste.criarPerfil(t, "Campo sem dados", "os:executar");
		agenteSemDados = DadosDeTeste.criarUsuario(t, "sub-ajudante-db", "ajudante@db.teste", t.cidadeA(),
				campoSemDados);
		var logradouro = UUID.randomUUID();
		try (var c = BancoDeTeste.comoSuperusuario(); var s = c.createStatement()) {
			s.execute(
					"""
							INSERT INTO imovel_localizacao (tenant_id, codigo_origem, unidade_id, geom, origem, precisao)
							VALUES ('%1$s', '2001002', '%2$s', ST_SetSRID(ST_MakePoint(-47.06, -22.90), 4674), 'GEOCODIFICADA', 'ENDERECO'),
							       ('%1$s', '2001003', '%2$s', ST_SetSRID(ST_MakePoint(-47.05, -22.90), 4674), 'GEOCODIFICADA', 'ENDERECO'),
							       ('%1$s', '2001004', '%2$s', ST_SetSRID(ST_MakePoint(-47.04, -22.90), 4674), 'GEOCODIFICADA', 'ENDERECO');
							INSERT INTO logradouro (id, tenant_id, unidade_id, codigo, tipo, nome, nome_busca)
							VALUES ('%3$s', '%1$s', '%4$s', 'L-1', 'Rua', 'Rua das Flores', 'rua das flores');
							INSERT INTO imovel_endereco (tenant_id, codigo_origem, unidade_id, logradouro_id, numero, numero_inteiro)
							VALUES ('%1$s', '2001002', '%2$s', '%3$s', '10', 10),
							       ('%1$s', '2001003', '%2$s', '%3$s', '11', 11),
							       ('%1$s', '2001004', '%2$s', '%3$s', '12', 12);
							"""
						.formatted(t.id(), t.setorA1(), logradouro, t.cidadeA()));
		}
	}

	@Test
	void doArquivoDaConcessionariaAoComprovanteDoAgente() throws Exception {
		// 1. Chave recebedora: só com recebedor:gerenciar; chave conferida e normalizada.
		var recebedor = """
				{"tipoChave":"CNPJ","chave":"%s","nome":"Saneamento Água Limpa","cidade":"Limeira",
				 "dominioPsp":"https://banco.com.br/"}""";
		enviar(put("/api/v1/recebedores-pix/" + t.concessao()), recebedor.formatted("11.222.333/0001-81"),
				"sub-gestor-db")
			.andExpect(status().isForbidden());
		enviar(put("/api/v1/recebedores-pix/" + t.concessao()), recebedor.formatted("11.222.333/0001-82"),
				"sub-admin-db")
			.andExpect(status().isUnprocessableEntity());
		enviar(put("/api/v1/recebedores-pix/" + t.concessao()), recebedor.formatted("11.222.333/0001-81"),
				"sub-admin-db")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.chave").value(CNPJ))
			.andExpect(jsonPath("$.nome").value("SANEAMENTO AGUA LIMPA"))
			.andExpect(jsonPath("$.cidade").value("LIMEIRA"))
			.andExpect(jsonPath("$.dominioPsp").value("banco.com.br"));

		// 2. Importação. 2001002: arrecadação sem Pix e boleto com Pix da chave
		// cadastrada.
		// 2001003: Pix de outra chave (recusado). 2001004: valor diferente do código de
		// barras (recusado), e a outra linha dela fica fora junto. 9999999: sem endereço.
		var pixDaEmpresa = PixCopiaECola.gerar(CNPJ, "Saneamento", "Limeira", new BigDecimal("150.75"), "X1").texto();
		var pixDeOutro = PixCopiaECola.gerar("52998224725", "Golpe", "Limeira", new BigDecimal("98.70"), "X2").texto();
		var csv = """
				matricula;nome_titular;referencia;vencimento;valor;codigo_barras;pix
				2001002;Maria da Silva;10/2026;15/11/2026;123,45;%s;
				2001002;Maria da Silva;11/2026;15/12/2026;150,75;%s;%s
				2001003;João Souza;11/2026;15/12/2026;98,70;%s;%s
				2001004;Ana Lima;11/2026;15/12/2026;10,00;%s;
				9999999;Fulano;11/2026;15/12/2026;98,70;%s;
				2001004;Ana Lima;12/2026;15/01/2027;98,70;%s;
				""".formatted(ARRECADACAO_123_45, BOLETO_150_75, pixDaEmpresa, ARRECADACAO_98_70, pixDeOutro,
				ARRECADACAO_123_45, ARRECADACAO_98_70, ARRECADACAO_98_70);
		mvc.perform(multipart("/api/v1/debitos").file(arquivo(csv)).with(token("sub-agente-db")))
			.andExpect(status().isForbidden());
		var importacao = mvc.perform(multipart("/api/v1/debitos").file(arquivo(csv)).with(token("sub-gestor-db")))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.linhas").value(6))
			.andExpect(jsonPath("$.imoveis").value(1))
			.andExpect(jsonPath("$.faturas").value(2))
			.andExpect(jsonPath("$.total").value(274.20))
			.andExpect(jsonPath("$.rejeitadas").value(3))
			.andExpect(jsonPath("$.rejeicoes[0].linha").value(4))
			.andExpect(jsonPath("$.rejeicoes[0].motivo").value(org.hamcrest.Matchers.containsString("chave")))
			.andExpect(jsonPath("$.rejeicoes[1].linha").value(5))
			.andExpect(jsonPath("$.rejeicoes[2].linha").value(6))
			.andReturn()
			.getResponse()
			.getContentAsString();
		assertThat(importacao).doesNotContain("Maria");
		mvc.perform(get("/api/v1/debitos").with(token("sub-gestor-db")))
			.andExpect(jsonPath("$.imoveis").value(1))
			.andExpect(jsonPath("$.faturas").value(2))
			.andExpect(jsonPath("$.posicaoEm").isNotEmpty());
		try (var c = BancoDeTeste.comoSuperusuario();
				var s = c.createStatement();
				var r = s.executeQuery("SELECT nome_cifrado FROM imovel_debito WHERE codigo_origem = '2001002'")) {
			assertThat(r.next()).isTrue();
			assertThat(r.getString(1)).doesNotContain("Maria");
		}

		// Arquivo sem nenhuma linha válida não apaga a posição.
		mvc.perform(multipart("/api/v1/debitos").file(arquivo("2001003;João;11/2026;15/12/2026;98,70;123;\n"))
			.with(token("sub-gestor-db"))).andExpect(status().isUnprocessableEntity());
		mvc.perform(get("/api/v1/debitos").with(token("sub-gestor-db"))).andExpect(jsonPath("$.imoveis").value(1));

		// 3. Programação e jornada com dois agentes na equipe.
		var hoje = LocalDate.now(FUSO);
		var opcoes = ler(mvc.perform(get("/api/v1/ordens/opcoes").with(token("sub-gestor-db"))));
		enviar(post("/api/v1/ordens/imoveis"), """
				{"servicoId":"%s","matriculas":["2001002","2001003","2001004"],"prioridade":"ALTA"}"""
			.formatted(servico(opcoes, "VISTORIA")), "sub-gestor-db").andExpect(status().isCreated());
		var os = new HashMap<String, String>();
		for (var item : ler(mvc.perform(get("/api/v1/ordens").with(token("sub-gestor-db")))).get("itens")) {
			os.put(item.get("matricula").asString(), item.get("id").asString());
		}
		enviar(post("/api/v1/ordens/programar"),
				"""
						{"ordens":["%s","%s","%s"],"equipeId":"%s","data":"%s"}""".formatted(os.get("2001002"),
						os.get("2001003"), os.get("2001004"), equipe(), hoje),
				"sub-gestor-db")
			.andExpect(status().isOk());
		var celular = UUID.randomUUID();
		var celularAjudante = UUID.randomUUID();
		campo("/api/v1/campo/dispositivo", """
				{"modelo":"Moto G","sistema":"Android 15","versaoApp":"1.0.0"}""", celular, "sub-agente-db")
			.andExpect(status().isOk());
		campo("/api/v1/campo/dispositivo", """
				{"modelo":"Moto E","sistema":"Android 14","versaoApp":"1.0.0"}""", celularAjudante, "sub-ajudante-db")
			.andExpect(status().isOk());
		campo("/api/v1/campo/jornada/inicio", """
				{"id":"%s","ocorridoEm":"%s","posicao":{"latitude":-22.90,"longitude":-47.07,"precisaoM":8}}"""
			.formatted(UUID.randomUUID(), Instant.now()), celular, "sub-agente-db").andExpect(status().isOk());

		// 4. Pacote: débito com nome, faturas, linha digitável e Pix (o do arquivo e um
		// gerado com a chave cadastrada).
		var pacote = ler(mvc.perform(get("/api/v1/campo/jornada").header(CELULAR, celular).with(token("sub-agente-db")))
			.andExpect(status().isOk()));
		var debito = ordem(pacote, os.get("2001002")).get("debito");
		assertThat(debito.get("nomeTitular").asString()).isEqualTo("Maria da Silva");
		assertThat(debito.get("total").decimalValue()).isEqualByComparingTo("274.20");
		assertThat(debito.get("recebedor").asString()).isEqualTo("SANEAMENTO AGUA LIMPA");
		var faturas = debito.get("faturas");
		assertThat(faturas).hasSize(2);
		assertThat(faturas.get(0).get("referencia").asString()).isEqualTo("2026-10");
		assertThat(faturas.get(0).get("linhaDigitavel").asString())
			.isEqualTo("82680000001-8 23450001202-1 61100000000-4 01234567000-9");
		var gerado = PixCopiaECola.ler(faturas.get(0).get("pix").asString());
		assertThat(gerado.chave()).isEqualTo(CNPJ);
		assertThat(gerado.valor()).isEqualByComparingTo("123.45");
		assertThat(faturas.get(1).get("pix").asString()).isEqualTo(pixDaEmpresa);
		assertThat(faturas.get(1).get("codigoBarras").asString())
			.isEqualTo("00193123400000150750000002026110012345678901");
		assertThat(ordem(pacote, os.get("2001003")).get("debito").isNull()).isTrue();
		assertThat(ordem(pacote, os.get("2001004")).get("debito").isNull()).isTrue();
		var versao = pacote.get("versao").asLong();

		// Sem dados_pessoais:ler, a matrícula vem mascarada e o débito não vai.
		var doAjudante = ler(mvc
			.perform(get("/api/v1/campo/jornada").header(CELULAR, celularAjudante).with(token("sub-ajudante-db")))
			.andExpect(status().isOk()));
		assertThat(ordem(doAjudante, os.get("2001002")).get("debito").isNull()).isTrue();
		assertThat(doAjudante.toString()).doesNotContain("Maria");

		// 5. Impressão pela fila: idempotente, visível na web e na trilha sem o nome.
		var impressao = UUID.randomUUID();
		var corpo = """
				{"id":"%s","total":274.20,"faturas":2,"ocorridoEm":"%s"}""".formatted(impressao, Instant.now());
		campo("/api/v1/campo/ordens/" + os.get("2001002") + "/impressoes-de-debito", corpo, celular, "sub-agente-db")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.id").value(impressao.toString()));
		campo("/api/v1/campo/ordens/" + os.get("2001002") + "/impressoes-de-debito", corpo, celular, "sub-agente-db")
			.andExpect(status().isOk());
		mvc.perform(get("/api/v1/ordens/" + os.get("2001002") + "/impressoes-de-debito").with(token("sub-gestor-db")))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(1))
			.andExpect(jsonPath("$[0].usuarioNome").value("agente@db.teste"))
			.andExpect(jsonPath("$[0].faturas").value(2));
		mvc.perform(get("/api/v1/campo/jornada").header(CELULAR, celular).with(token("sub-agente-db")))
			.andExpect(jsonPath("$.ordens[?(@.ordem.id == '%s')].debito.impressoEm".formatted(os.get("2001002")))
				.isNotEmpty());
		try (var c = BancoDeTeste.comoSuperusuario(); var s = c.createStatement(); var r = s.executeQuery("""
				SELECT tipo, detalhes::text FROM evento_auditoria
				 WHERE tipo IN ('DEBITO_IMPRESSO', 'DEBITOS_IMPORTADOS', 'RECEBEDOR_PIX_ALTERADO')""")) {
			var tipos = new java.util.HashSet<String>();
			while (r.next()) {
				tipos.add(r.getString(1));
				assertThat(r.getString(2)).doesNotContain("Maria", "Silva");
			}
			assertThat(tipos).containsExactlyInAnyOrder("DEBITO_IMPRESSO", "DEBITOS_IMPORTADOS",
					"RECEBEDOR_PIX_ALTERADO");
		}

		// 6. O relatório do titular mostra o nome e as faturas.
		enviar(post("/api/v1/titulares/relatorio"), """
				{"matricula":"2001002","protocolo":"P-54"}""", "sub-admin-db").andExpect(status().isOk())
			.andExpect(jsonPath("$.debito.nomeTitular").value("Maria da Silva"))
			.andExpect(jsonPath("$.debito.faturas.length()").value(2))
			.andExpect(jsonPath("$.debito.impressoes").value(1));

		// 7. Nova posição: 2001002 pagou e sai; 2001003 entra com Pix dinâmico do PSP
		// cadastrado. O pacote incremental traz as OS de novo.
		var segunda = """
				2001003;João Souza;11/2026;15/12/2026;123,45;%s;%s
				""".formatted(ARRECADACAO_123_45, DINAMICO);
		Thread.sleep(5);
		mvc.perform(multipart("/api/v1/debitos").file(arquivo(segunda)).with(token("sub-gestor-db")))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.imoveis").value(1))
			.andExpect(jsonPath("$.substituidos").value(1));
		var depois = ler(mvc
			.perform(get("/api/v1/campo/jornada").param("desde", String.valueOf(versao))
				.header(CELULAR, celular)
				.with(token("sub-agente-db")))
			.andExpect(status().isOk()));
		assertThat(depois.get("versao").asLong()).isGreaterThan(versao);
		assertThat(ordem(depois, os.get("2001002")).get("debito").isNull()).isTrue();
		assertThat(ordem(depois, os.get("2001003")).get("debito").get("faturas").get(0).get("pix").asString())
			.isEqualTo(DINAMICO);
	}

	@Test
	void pixDinamicoDeOutroPspERecusado() throws Exception {
		var outro = DadosDeTeste.criarTenant("Débitos PSP");
		DadosDeTeste.criarUsuario(outro, "sub-admin-psp", "admin@psp.teste", outro.grupo());
		var logradouro = UUID.randomUUID();
		try (var c = BancoDeTeste.comoSuperusuario(); var s = c.createStatement()) {
			s.execute("""
					INSERT INTO logradouro (id, tenant_id, unidade_id, codigo, tipo, nome, nome_busca)
					VALUES ('%3$s', '%1$s', '%2$s', 'L-1', 'Rua', 'Rua A', 'rua a');
					INSERT INTO imovel_endereco (tenant_id, codigo_origem, unidade_id, logradouro_id, numero)
					VALUES ('%1$s', '3001', '%2$s', '%3$s', '1');
					""".formatted(outro.id(), outro.cidadeA(), logradouro));
		}
		var admin = jwt().jwt(j -> j.issuer(outro.emissor()).subject("sub-admin-psp"));
		mvc.perform(
				put("/api/v1/recebedores-pix/" + outro.concessao()).contentType(MediaType.APPLICATION_JSON).content("""
						{"tipoChave":"EMAIL","chave":"pix@empresa.com.br","nome":"Empresa","cidade":"Rio Claro",
						 "dominioPsp":"outro-psp.com.br"}""").with(admin))
			.andExpect(status().isOk());
		mvc.perform(multipart("/api/v1/debitos")
			.file(arquivo("3001;Fulano;11/2026;15/12/2026;123,45;%s;%s\n".formatted(ARRECADACAO_123_45, DINAMICO)))
			.with(admin))
			.andExpect(status().isUnprocessableEntity())
			.andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("PSP")));
	}

	private static JsonNode ordem(JsonNode pacote, String id) {
		for (var o : pacote.get("ordens")) {
			if (o.get("ordem").get("id").asString().equals(id)) {
				return o;
			}
		}
		throw new AssertionError("OS fora do pacote: " + id);
	}

	/** Equipe com os dois agentes, todas as habilidades e caminhão (RN-23). */
	private String equipe() throws Exception {
		var opcoes = ler(mvc.perform(get("/api/v1/equipes/opcoes").with(token("sub-admin-db"))));
		String vacuo = null;
		for (var v : opcoes.get("veiculos")) {
			if ("CAMINHAO_VACUO".equals(v.get("codigo").asString())) {
				vacuo = v.get("id").asString();
			}
		}
		var habilidades = new java.util.StringJoiner(",");
		opcoes.get("habilidades").forEach(h -> habilidades.add("\"" + h.get("id").asString() + "\""));
		return ler(enviar(post("/api/v1/equipes"),
				"""
						{"unidadeId":"%s","nome":"Equipe dos débitos","tipo":"PROPRIA","ativa":true,"membros":["%s","%s"],
						 "operacao":{"jornadaInicio":"00:00","jornadaFim":"23:59","pausaMin":0,"tipoVeiculoId":"%s",
						 "habilidades":[%s],"base":{"latitude":-22.90,"longitude":-47.07}}}"""
					.formatted(t.cidadeA(), agente, agenteSemDados, vacuo, habilidades),
				"sub-admin-db")
			.andExpect(status().isCreated())).get("id").asString();
	}

	private static MockMultipartFile arquivo(String csv) {
		return new MockMultipartFile("arquivo", "debitos.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8));
	}

	private static String servico(JsonNode opcoes, String codigo) {
		for (var s : opcoes.get("servicos")) {
			if (s.get("codigo").asString().equals(codigo)) {
				return s.get("id").asString();
			}
		}
		throw new AssertionError("Serviço não encontrado: " + codigo);
	}

	private ResultActions campo(String url, String corpo, UUID celular, String sub) throws Exception {
		return mvc.perform(post(url).contentType(MediaType.APPLICATION_JSON)
			.content(corpo)
			.header(CELULAR, celular)
			.with(token(sub)));
	}

	private ResultActions enviar(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder pedido,
			String corpo, String sub) throws Exception {
		return mvc.perform(pedido.contentType(MediaType.APPLICATION_JSON).content(corpo).with(token(sub)));
	}

	private JsonNode ler(ResultActions resposta) throws Exception {
		return json.readTree(resposta.andReturn().getResponse().getContentAsString());
	}

	private static RequestPostProcessor token(String sub) {
		return jwt().jwt(j -> j.issuer(t.emissor()).subject(sub));
	}

}
