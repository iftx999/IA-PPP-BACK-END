package dev.aurora.privacidade.controller;

import java.util.UUID;

import dev.aurora.BancoDeTeste;
import dev.aurora.DadosDeTeste;
import dev.aurora.DadosDeTeste.Tenant;
import dev.aurora.TestcontainersConfiguration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * ADR 0041 (LGPD, art. 18, I e II): o relatório traz tudo o que a Aurora guarda da
 * matrícula — situações, ponto, endereço, final do celular, OS com fotos e avisos de
 * chegada —, respeita o escopo de quem atende, entrega as fotos só da mesma matrícula e
 * deixa na trilha o protocolo sem a matrícula inteira.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class TitularApiTest {

	private static final String MATRICULA = "2001002";

	private static final byte[] JPEG = { (byte) 0xff, (byte) 0xd8, (byte) 0xff, (byte) 0xe0 };

	private static Tenant t;

	private static UUID admin;

	@Autowired
	MockMvc mvc;

	@Autowired
	JsonMapper json;

	@BeforeAll
	static void dados() throws Exception {
		t = DadosDeTeste.criarTenant("Titular");
		DadosDeTeste.criarHistoricoDeImoveis(t);
		DadosDeTeste.semearCatalogo(t);
		admin = DadosDeTeste.criarUsuario(t, "sub-admin-tit", "admin@tit.teste", t.grupo());
		var atendente = DadosDeTeste.criarPerfil(t, "Atendente", "titular:atender");
		DadosDeTeste.criarUsuario(t, "sub-atendente-b", "atendente@tit.teste", t.cidadeB(), atendente);
		var leitor = DadosDeTeste.criarPerfil(t, "Leitor", "indicador:ler", "dados_pessoais:ler");
		DadosDeTeste.criarUsuario(t, "sub-leitor-tit", "leitor@tit.teste", t.grupo(), leitor);
		try (var c = BancoDeTeste.comoSuperusuario(); var s = c.createStatement()) {
			s.execute(
					"""
							INSERT INTO imovel_localizacao (tenant_id, codigo_origem, unidade_id, geom, origem, precisao)
							VALUES ('%1$s', '%2$s', '%3$s', ST_SetSRID(ST_MakePoint(-47.06, -22.90), 4674), 'GEOCODIFICADA', 'ENDERECO');
							INSERT INTO logradouro (id, tenant_id, unidade_id, codigo, tipo, nome, bairro, nome_busca)
							VALUES ('%4$s', '%1$s', '%5$s', 'L-1', 'Rua', 'Rua das Flores', 'Centro', 'rua das flores');
							INSERT INTO imovel_endereco (tenant_id, codigo_origem, unidade_id, logradouro_id, numero, numero_inteiro, complemento)
							VALUES ('%1$s', '%2$s', '%3$s', '%4$s', '10', 10, 'Fundos');
							INSERT INTO imovel_contato (tenant_id, codigo_origem, telefone_cifrado, final_telefone)
							VALUES ('%1$s', '%2$s', 'cifrado-nao-pode-sair', '5432');
							"""
						.formatted(t.id(), MATRICULA, t.setorA1(), UUID.randomUUID(), t.cidadeA()));
		}
	}

	@Test
	void relatorioCompletoFotoEscopoETrilha() throws Exception {
		var opcoes = ler(mvc.perform(get("/api/v1/ordens/opcoes").with(token("sub-admin-tit"))));
		mvc.perform(post("/api/v1/ordens/imoveis").contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"servicoId":"%s","matriculas":["%s","2001003"],"prioridade":"ALTA"}"""
				.formatted(servico(opcoes, "VISTORIA"), MATRICULA))
			.with(token("sub-admin-tit"))).andExpect(status().isCreated());
		String os = null;
		String outraOs = null;
		for (var item : ler(mvc.perform(get("/api/v1/ordens").with(token("sub-admin-tit")))).get("itens")) {
			if (MATRICULA.equals(item.get("matricula").asString())) {
				os = item.get("id").asString();
			}
			else {
				outraOs = item.get("id").asString();
			}
		}
		var foto = UUID.randomUUID();
		var fotoDeOutro = UUID.randomUUID();
		var dispositivo = UUID.randomUUID();
		var equipe = UUID.randomUUID();
		try (var c = BancoDeTeste.comoSuperusuario(); var s = c.createStatement()) {
			s.execute(
					"""
							INSERT INTO dispositivo (id, tenant_id, usuario_id, modelo, sistema, versao_app)
							VALUES ('%3$s', '%1$s', '%2$s', 'Moto G', 'Android 15', '1.0.0');
							INSERT INTO os_anexo (id, tenant_id, os_id, unidade_id, tipo_midia, tamanho, recebido, sha256, conteudo,
							                      situacao, usuario_id, dispositivo_id, concluido_em)
							VALUES ('%4$s', '%1$s', '%5$s', '%6$s', 'image/jpeg', 4, 4, repeat('a', 64), '\\xffd8ffe0',
							        'DISPONIVEL', '%2$s', '%3$s', now()),
							       ('%7$s', '%1$s', '%5$s', '%6$s', 'image/jpeg', 10, 0, repeat('b', 64), '\\x',
							        'RECEBENDO', '%2$s', '%3$s', NULL),
							       ('%8$s', '%1$s', '%9$s', '%6$s', 'image/jpeg', 4, 4, repeat('c', 64), '\\xffd8ffe0',
							        'DISPONIVEL', '%2$s', '%3$s', now());
							INSERT INTO equipe (id, tenant_id, unidade_id, nome, tipo) VALUES ('%10$s', '%1$s', '%11$s', 'Equipe T', 'PROPRIA');
							INSERT INTO aviso_de_chegada (id, tenant_id, os_id, equipe_id, usuario_id, dispositivo_id, minutos,
							                              final_telefone, situacao, provedor, ocorrido_em)
							VALUES (gen_random_uuid(), '%1$s', '%5$s', '%10$s', '%2$s', '%3$s', 10, '5432', 'REGISTRADO', 'registro', now());
							"""
						.formatted(t.id(), admin, dispositivo, foto, os, t.setorA1(), UUID.randomUUID(), fotoDeOutro,
								outraOs, equipe, t.cidadeA()));
		}

		// Sem a permissão: 403. Dados inválidos: 400.
		relatorio("sub-leitor-tit", MATRICULA, "P-1").andExpect(status().isForbidden());
		relatorio("sub-admin-tit", MATRICULA, " ").andExpect(status().isBadRequest());

		var resposta = relatorio("sub-admin-tit", MATRICULA, "LGPD-2026-0042").andExpect(status().isOk())
			.andExpect(jsonPath("$.encontrado").value(true))
			.andExpect(jsonPath("$.protocolo").value("LGPD-2026-0042"))
			.andExpect(jsonPath("$.situacoes", hasSize(3)))
			.andExpect(jsonPath("$.localizacao.latitude").value(-22.90))
			.andExpect(jsonPath("$.endereco.logradouro").value("Rua das Flores"))
			.andExpect(jsonPath("$.endereco.numero").value("10"))
			.andExpect(jsonPath("$.endereco.complemento").value("Fundos"))
			.andExpect(jsonPath("$.contato.finalTelefone").value("5432"))
			.andExpect(jsonPath("$.ordens", hasSize(1)))
			.andExpect(jsonPath("$.ordens[0].servico").value("Vistoria de viabilidade"))
			// A foto incompleta e a de outra matrícula ficam fora.
			.andExpect(jsonPath("$.ordens[0].fotos", hasSize(1)))
			.andExpect(jsonPath("$.ordens[0].fotos[0].id").value(foto.toString()))
			.andExpect(jsonPath("$.avisosDeChegada", hasSize(1)))
			.andExpect(jsonPath("$.avisosDeChegada[0].situacao").value("REGISTRADO"))
			.andReturn()
			.getResponse()
			.getContentAsString();
		assertThat(resposta).doesNotContain("cifrado-nao-pode-sair");

		// Fora do escopo de quem atende (outro município): nada encontrado.
		relatorio("sub-atendente-b", MATRICULA, "P-2").andExpect(status().isOk())
			.andExpect(jsonPath("$.encontrado").value(false))
			.andExpect(jsonPath("$.ordens", hasSize(0)));

		// Matrícula que a Aurora não guarda: confirmação negativa (art. 18, I).
		relatorio("sub-admin-tit", "0000000", "P-3").andExpect(status().isOk())
			.andExpect(jsonPath("$.encontrado").value(false));

		// Foto: só da mesma matrícula e completa.
		mvc.perform(post("/api/v1/titulares/fotos/{id}", foto).contentType(MediaType.APPLICATION_JSON)
			.content(pedido(MATRICULA, "LGPD-2026-0042"))
			.with(token("sub-admin-tit")))
			.andExpect(status().isOk())
			.andExpect(header().string("Content-Type", "image/jpeg"))
			.andExpect(header().string("Cache-Control", "no-store"))
			.andExpect(content().bytes(JPEG));
		mvc.perform(post("/api/v1/titulares/fotos/{id}", fotoDeOutro).contentType(MediaType.APPLICATION_JSON)
			.content(pedido(MATRICULA, "LGPD-2026-0042"))
			.with(token("sub-admin-tit"))).andExpect(status().isNotFound());
		mvc.perform(post("/api/v1/titulares/fotos/{id}", foto).contentType(MediaType.APPLICATION_JSON)
			.content(pedido(MATRICULA, "LGPD-2026-0042"))
			.with(token("sub-atendente-b"))).andExpect(status().isNotFound());

		// Trilha: protocolo e contagens, matrícula só mascarada.
		try (var c = BancoDeTeste.comoSuperusuario(); var s = c.createStatement(); var r = s.executeQuery("""
				SELECT detalhes::text FROM evento_auditoria
				 WHERE tenant_id = '%s' AND tipo = 'ATENDIMENTO_AO_TITULAR'""".formatted(t.id()))) {
			var eventos = new java.util.ArrayList<String>();
			while (r.next()) {
				eventos.add(r.getString(1));
			}
			assertThat(eventos).hasSize(4);
			assertThat(eventos).allSatisfy(e -> assertThat(e).doesNotContain(MATRICULA));
			assertThat(eventos)
				.anySatisfy(e -> assertThat(e).contains("LGPD-2026-0042", "\"fotos\": 1", "\"avisosDeChegada\": 1"));
			assertThat(eventos).anySatisfy(e -> assertThat(e).contains("LGPD-2026-0042", "\"foto\": "));
		}
	}

	private ResultActions relatorio(String sub, String matricula, String protocolo) throws Exception {
		return mvc.perform(post("/api/v1/titulares/relatorio").contentType(MediaType.APPLICATION_JSON)
			.content(pedido(matricula, protocolo))
			.with(token(sub)));
	}

	private static String pedido(String matricula, String protocolo) {
		return """
				{"matricula":"%s","protocolo":"%s"}""".formatted(matricula, protocolo);
	}

	private static String servico(JsonNode opcoes, String codigo) {
		for (var s : opcoes.get("servicos")) {
			if (s.get("codigo").asString().equals(codigo)) {
				return s.get("id").asString();
			}
		}
		throw new AssertionError("Serviço não encontrado: " + codigo);
	}

	private JsonNode ler(ResultActions resposta) throws Exception {
		return json.readTree(resposta.andReturn().getResponse().getContentAsString());
	}

	private static RequestPostProcessor token(String sub) {
		return jwt().jwt(j -> j.issuer(t.emissor()).subject(sub));
	}

}
