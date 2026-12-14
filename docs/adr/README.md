# Registros de decisão de arquitetura (ADR)

Formato curto: **Contexto**, **Decisão**, **Consequências**. Um ADR aceito não é editado; uma mudança de rumo
gera um novo ADR que o substitui.

| # | Decisão | Status |
|---|---------|--------|
| [0001](0001-monolito-modular.md) | Monólito modular com Spring Modulith e camadas por módulo | Aceito |
| [0002](0002-multitenant-rls.md) | Multi-tenant em banco compartilhado com Row-Level Security | Aceito |
| [0003](0003-identidade-keycloak.md) | Identidade no Keycloak, um emissor por tenant | Aceito |
| [0004](0004-schema-herdado.md) | Schema reconstruído a partir do banco da versão anterior | Aceito |
| [0005](0005-java-21.md) | Java 21 LTS em vez de Java 25 | Aceito |
| [0006](0006-acesso-a-dados.md) | JdbcClient com SQL explícito para leituras analíticas | Aceito |
| [0007](0007-repositorios-separados.md) | Repositórios separados para back-end e front-end | Aceito |
| [0008](0008-qualidade-no-build.md) | Formatação, cobertura e documentação da API verificadas no build | Aceito |
| [0009](0009-trilha-de-auditoria.md) | Trilha de auditoria encadeada por HMAC | Aceito |
| [0010](0010-biblioteca-de-componentes.md) | Angular Material como base dos componentes de interface | Aceito |
| [0011](0011-gestao-de-usuarios-no-provedor.md) | Gestão de usuários pela Admin API do provedor de identidade | Aceito |
| [0012](0012-hierarquia-de-unidades.md) | Hierarquia de unidades e caminho ltree | Aceito |
| [0013](0013-permissao-por-unidade.md) | Permissão vale só na unidade onde foi concedida | Aceito |
| [0014](0014-extracao-de-contratos-com-ia.md) | Extração de itens contratuais com o Claude e revisão humana obrigatória | Aceito |
| [0015](0015-alertas-e-tarefas-agendadas.md) | Alertas por sincronização de condições e tarefas agendadas com trava no banco | Aceito |
| [0016](0016-ingestao-de-cargas.md) | Ingestão de cargas pelo Agente Aurora e por arquivo | Aceito |
| [0017](0017-mapa-e-tiles-vetoriais.md) | Mapa: tiles vetoriais do PostGIS, camadas leves e exportação do visível | Aceito |
| [0018](0018-assistente-com-fontes.md) | Assistente com fontes: ferramentas fixas, fontes numeradas e verificação dos números | Aceito |
| [0019](0019-provedor-de-ia-configuravel.md) | Provedor de IA configurável: Claude (padrão) ou OpenAI | Aceito |
| [0020](0020-aditivos-e-historico-de-metas.md) | Aditivo contratual substitui metas com histórico | Aceito |
| [0021](0021-ocr-de-contratos-digitalizados.md) | OCR local de contratos digitalizados com Tesseract | Aceito |
| [0022](0022-implantacao-e-observabilidade.md) | Implantação em contêineres, host único e observabilidade | Aceito |
| [0023](0023-verificacao-em-duas-etapas.md) | Verificação em duas etapas: TOTP no Keycloak, política conferida pela API | Aceito |
| [0024](0024-alertas-de-ritmo-prazo-e-email.md) | Alertas de ritmo e de prazo contratual e notificação por e-mail | Aceito |
| [0025](0025-sso-corporativo.md) | SSO corporativo: IdP da empresa no realm do tenant, só para pessoas convidadas | Aceito |
| [0026](0026-prazos-recorrentes.md) | Prazos e obrigações recorrentes: agenda no item aprovado e cumprimento por vencimento | Aceito |
| [0027](0027-administracao-da-plataforma.md) | Administração da plataforma: clientes pela tela, realm por cliente e contexto de plataforma | Aceito |
| [0028](0028-trilha-de-acesso-e-sessoes.md) | Trilha de acesso e sessões: eventos do Keycloak copiados para a auditoria | Aceito |
| [0029](0029-retencao-da-auditoria.md) | Retenção da trilha de auditoria: prazo por cliente, expurgo do começo da cadeia e âncora | Aceito |
| [0030](0030-disjuntores.md) | Disjuntores nas chamadas à IA e ao provedor de identidade | Aceito |
| [0031](0031-arquitetura-verificada-e-mutacao.md) | Regras de camadas no ArchUnit e testes de mutação nas regras de negócio | Aceito |
| [0032](0032-analise-estatica-e-dependencias.md) | Análise estática, varredura de dependências e CodeQL no CI | Aceito |
| [0033](0033-antivirus-nos-envios.md) | Antivírus nos arquivos enviados (ClamAV) | Aceito |
| [0034](0034-testes-de-carga.md) | Testes de carga: k6 nas leituras e JUnit na carga mensal | Aceito |
| [0035](0035-simulador-de-penalidades.md) | Simulador de penalidades: regra calculável na penalidade aprovada e projeção mês a mês | Aceito |
| [0036](0036-campanhas-e-ordens-de-servico.md) | Campanhas de ligação e ordens de serviço, conferidas pela carga mensal | Aceito |
| [0038](0038-situacao-mensal-particionada.md) | Situação mensal dos imóveis particionada por ano | Aceito |
| [0041](0041-atendimento-ao-titular.md) | Atendimento ao titular (LGPD, art. 18, I e II): relatório da matrícula e entrega das fotos | Aceito |
| [0042](0042-catalogo-de-servicos.md) | Catálogo de serviços de campo: serviços versionados com parâmetros de encerramento | Aceito |
| [0043](0043-logradouros-e-trechos.md) | Logradouros e trechos da concessionária e o endereço dos imóveis | Aceito |
| [0044](0044-os-generica-e-programacao.md) | OS genérica do catálogo e programação por imóvel, trecho e logradouro | Aceito |
| [0045](0045-execucao-de-campo-na-api.md) | Execução de campo na API: eventos idempotentes, jornada, fotos em partes, conflitos e celulares | Aceito |
| [0046](0046-roteirizacao.md) | Roteirização: Valhalla para a malha viária, Timefold para a ordem e a equipe de cada OS | Aceito |
| [0047](0047-app-de-campo-flutter.md) | App de campo em Flutter: projeto próprio, login OIDC com PKCE, PIN e sessão sem rede | Aceito |
| [0048](0048-rota-no-inicio-da-jornada.md) | Rota calculada no início da jornada (posição do agente) e mapa da rota no app | Aceito |
| [0049](0049-acompanhamento-da-operacao.md) | Acompanhamento da operação de campo (mapa do dia, indicadores) e sugestões automáticas de reotimização | Aceito |
| [0050](0050-confirmacao-da-rota-avisos-e-modo-noturno.md) | Confirmação da nova rota pelo agente, avisos da operação e modo noturno do app | Aceito |
| [0051](0051-fotos-cifradas-alerta-de-emergencial-e-modo-luva.md) | Fotos cifradas no celular, alerta de OS emergencial e modo luva | Aceito |
| [0052](0052-aviso-de-chegada-ao-morador.md) | "Estou chegando": aviso de chegada ao morador por SMS, com o celular cifrado | Aceito |
| [0053](0053-fotos-nas-fases-da-os.md) | Foto e observação nas fases da OS (iniciar, paralisar, retomar, devolver), configuráveis por serviço | Aceito |
| [0054](0054-debitos-dos-imoveis-cortados-no-campo.md) | Débitos dos imóveis cortados: chave Pix recebedora, importação conferida e impressão térmica pelo app | Aceito |
