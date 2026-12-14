package dev.aurora.campanhas.controller;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import dev.aurora.campanhas.model.RecebedorPix;
import dev.aurora.campanhas.service.RecebedorPixService;
import dev.aurora.contexto.ExigePermissao;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Chave Pix recebedora da empresa por unidade (ADR 0054): confere os Pix do arquivo de
 * débitos e gera o das faturas que vêm sem ele.
 */
@RestController
@RequestMapping("/api/v1/recebedores-pix")
@ExigePermissao("recebedor:gerenciar")
class RecebedorPixController {

	/**
	 * @param nome e {@code cidade} como saem no Pix: sem acento, até 25 e 15 caracteres
	 * @param dominioPsp domínio do PSP dos Pix dinâmicos (ex.: pix.banco.com.br)
	 */
	record RecebedorPixResponse(UUID unidadeId, String unidadeNome, RecebedorPix.TipoChave tipoChave, String chave,
			String nome, String cidade, @Nullable String dominioPsp, Instant atualizadoEm) {

		static RecebedorPixResponse de(RecebedorPix r) {
			return new RecebedorPixResponse(r.unidadeId(), r.unidadeNome(), r.tipoChave(), r.chave(), r.nome(),
					r.cidade(), r.dominioPsp(), r.atualizadoEm());
		}

	}

	record RecebedorPixRequest(@NotNull RecebedorPix.TipoChave tipoChave, @NotBlank @Size(max = 100) String chave,
			@NotBlank @Size(max = 60) String nome, @NotBlank @Size(max = 60) String cidade,
			@Nullable @Size(max = 120) String dominioPsp) {
	}

	private final RecebedorPixService recebedores;

	RecebedorPixController(RecebedorPixService recebedores) {
		this.recebedores = recebedores;
	}

	@GetMapping
	List<RecebedorPixResponse> listar() {
		return recebedores.listar().stream().map(RecebedorPixResponse::de).toList();
	}

	@PutMapping("/{unidade}")
	RecebedorPixResponse gravar(@PathVariable UUID unidade, @Valid @RequestBody RecebedorPixRequest pedido) {
		return RecebedorPixResponse.de(recebedores.gravar(unidade, pedido.tipoChave(), pedido.chave(), pedido.nome(),
				pedido.cidade(), pedido.dominioPsp()));
	}

	@DeleteMapping("/{unidade}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void remover(@PathVariable UUID unidade) {
		recebedores.remover(unidade);
	}

}
