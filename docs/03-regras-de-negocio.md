# 3. Regras de negócio

Os exemplos numéricos vêm do vídeo de demonstração (dados fictícios) e foram conferidos.

## RN-01 · Adesão

```
adesão (%) = imóveis ligados / imóveis com rede disponível × 100
```

- "Com rede disponível" = ligados + factíveis sem ligação + cortados.
- Imóveis **sem rede** ficam fora do denominador.
- Calculada por **competência (mês)** e para cada nível: setor, município e concessão.
- A adesão de um nível superior é a soma dos ligados e dos com rede dos níveis abaixo (não a média dos percentuais).

**Exemplo [Visto]:** Concessão A em ago/2026: 8.761 ligados de 11.400 com rede → 76,85% (exibido 76,9%).

## RN-02 · Imóveis sem ligação

```
sem ligação = com rede disponível − ligados = factíveis + cortados
```

**Exemplo [Visto]:** 11.400 − 8.761 = **2.639** = 2.431 factíveis + 208 cortados.

| Situação do imóvel | Significado |
|--------------------|-------------|
| Ligado | Tem ligação ativa à rede |
| Factível | A rede pública passa na rua e está à disposição, mas o imóvel (ou economia) ainda não fez a conexão física com o sistema da concessionária |
| Cortado | Tem conexão física, mas o serviço está interrompido: corte por falta de pagamento ou suspensão a pedido do cliente |
| Sem rede | Rede ainda não chega ao imóvel; fora da adesão |

- "Sem ligação há" = meses desde a última situação ligada. "Origem" mostra o último mês ligado (ex.: "Ligado até jul/2026").
- **Factível × cortado** (definição do autor, 01/11/2026): a diferença é a conexão física. Factível nunca se conectou;
  cortado está conectado, com o serviço interrompido por inadimplência ou a pedido do cliente. Os dois contam em "com
  rede disponível" e em "sem ligação", e não entram nos ligados. A situação vem do sistema comercial em cada carga.
- **Motivo do corte** (opcional na carga): `INADIMPLENCIA` (falta de pagamento) ou `A_PEDIDO` (suspensão a pedido do
  cliente). A tela Sem ligação mostra o motivo e quantos cortados há por motivo.
- **Consistência:** como factível nunca teve conexão física, um imóvel que aparece ligado ou cortado numa competência
  anterior e chega como factível é gravado (a origem manda), mas a carga registra um aviso para conferência.

## RN-03 · Situação da unidade (semáforo)

Cada meta tem **percentual de meta** e **limite de alerta** (alerta ≤ meta).

| Condição | Situação | Severidade do alerta |
|----------|----------|----------------------|
| adesão ≥ meta | **Meta atingida** | — |
| limite de alerta ≤ adesão < meta | **Atenção** | Atenção |
| adesão < limite de alerta | **Abaixo do alerta** | Crítico |
| unidade sem meta aplicável | **Sem meta** | — |

**Exemplos [Visto]:**
- Concessão A: 76,9% com meta 80% e alerta 75% → **Atenção**.
- Cidade B: 68,0% com meta 75% e alerta 70% → **Abaixo do alerta**.
- Cidade A: 85,4% com meta 85% → **Meta atingida**.

## RN-04 · Variação

`variação (p.p.) = adesão do mês − adesão do mês anterior`. Positiva em verde, negativa em vermelho.
**Exemplo:** +0,7 p.p. na concessão A.

## RN-05 · Projeção "no ritmo"

1. **Ritmo atual** = média mensal de novas ligações nos **últimos 6 meses**, **excluindo meses em que a rede mudou** (expansão altera o denominador).
   Implementação: a janela recua até 6 meses **enquanto o tamanho da rede for o atual**; o mês da mudança e os anteriores
   saem. É a única leitura que reproduz o demo: rede cresceu em abr/2026 → base mai–ago = (8.761 − 8.357) / 4 = **101/mês**
   (excluir só abril daria 75/mês).
2. **Denominador futuro** = rede do tamanho atual (sem prever expansão).
3. **Projeção na data da meta** = (ligados atuais + ritmo × meses restantes) / com rede.
4. **Ligações que faltam** = meta% × com rede − ligados.
5. **Ritmo necessário** = faltam / meses restantes até o fim da vigência.
6. **Veredito:** se a projeção ≥ meta, "No ritmo, a meta sai em <mês>"; senão, indicar o déficit.

**Exemplo [Visto]** (ago/2026, meta 80% até dez/2026):
- Faltam: 0,80 × 11.400 − 8.761 = **359**.
- Meses restantes: set, out, nov, dez = **4** → ritmo necessário ≈ **90/mês**.
- Ritmo atual: **101/mês** → projeção = (8.761 + 101×4) / 11.400 = **80,4%**.

## RN-06 · Metas

- Uma meta pertence a **uma unidade** e a um **período de vigência** (início; fim opcional = "sem fim").
- **Origem:** `CONTRATO` (vem de item aprovado, com contrato, cláusula e página) ou `MANUAL`.
- **Herança:** unidade sem meta própria vigente usa a meta da unidade acima; a tela mostra "Segue <unidade> · <meta>".
- **Meta própria** substitui a herdada na unidade (e é herdada pelas filhas).
- Metas de contrato só nascem de **extração aprovada** (RN-10).
- Vigências da mesma unidade não podem se sobrepor. **Aditivo** aprovado encerra na véspera (ou substitui, se
  retroativo) as metas de contrato que cruzam a vigência nova, com histórico; meta manual sobreposta impede
  (ADR 0020).

## RN-07 · Alertas

| Tipo | Gatilho | Severidade |
|------|---------|------------|
| Adesão abaixo do limite de alerta | RN-03 = Abaixo do alerta | Crítico |
| Adesão abaixo da meta | RN-03 = Atenção | Atenção |
| Fonte de dados atrasada | `agora − última carga > atraso máximo` | Atenção |

- Verificação **a cada 15 minutos**.
- O alerta tem estados **Aberto → Reconhecido** e **Resolvido automaticamente** quando a condição deixa de valer.
- Não duplicar alerta aberto para a mesma unidade e condição.
- Mensagem inclui adesão, meta, limite, competência e desde quando.

## RN-08 · Dados atrasados

- Cada fonte tem **atraso máximo** configurável (ex.: 2 dias).
- O rodapé do menu mostra "Dados de <mês> · N fontes atrasadas".
- Indicadores exibidos com fonte atrasada continuam visíveis, mas com aviso de que podem estar desatualizados.

## RN-09 · Localização dos imóveis e privacidade

- O endereço **não sai da concessionária**. O agente local cruza matrícula/endereço com o **CNEFE do IBGE** e envia à Aurora somente **matrícula + ponto**.
- Sem correspondência exata → ponto marcado como **localização aproximada**.
- A Aurora **não armazena nome do cliente nem endereço** (a confirmar para a nova versão; é a decisão de projeto).
- Exceção aprovada em 17/11/2026 (doc 10, 10.11; entra no M2): logradouros e trechos da concessionária e o número do
  imóvel, para programar e levar a equipe à porta; acesso restrito (`os:programar`, `os:executar` só nas OS da equipe,
  `logradouro:gerenciar`) e auditado; nunca o nome do morador.
- Exceção pedida em 14/12/2026 (ADR 0054; aprovação do DPO pendente, RIPD seção 3): o **nome do titular** dos imóveis
  com débito importado, cifrado no banco e mostrado só no comprovante de débito do app (com `dados_pessoais:ler`) e
  no relatório do titular; sai na próxima importação em que o imóvel não tiver débito.
- Rede de esgoto: trecho **confirmado** (linha contínua) ou **presumido, a conferir** (tracejada).

## RN-10 · Extração de contrato pela IA

1. Upload do PDF cria uma **extração** (status Processando → Pendente de revisão).
2. A IA gera **itens** com: tipo, unidade alvo, valores, vigência, **cláusula, página e trecho**.
3. O usuário **aprova, edita ou rejeita** cada item. Edições preservam o valor original da IA.
4. Só itens **aprovados** geram metas (origem Contrato) e referências de cláusula.
5. Item sem cláusula/página identificável não pode ser aprovado sem o usuário preencher a referência.
6. Aprovação e rejeição são auditadas (quem, quando, o quê).
7. A IA **nunca** grava direto em metas.

## RN-11 · Assistente

- Respostas só com números vindos das bases da plataforma.
- Cada número exibe **fonte** (chip numerado) e **linhas de dados** expansíveis.
- Respeita o **escopo** e as permissões do usuário (não revela unidades fora do escopo).
- Sem dado disponível → informa que não encontrou, em vez de estimar.
- Registra feedback "Ajudou? Sim / Tem erro" para melhoria.

## RN-12 · Exportações e auditoria

- Exportação (CSV/PDF) do painel, da lista sem ligação e da área do mapa respeita o escopo do usuário.
- Cada emissão gera **registro de auditoria**: usuário, data/hora, tipo, filtros/área, quantidade de linhas.
- A exportação do mapa inclui **apenas o que está visível** (camadas ligadas e área atual).

## RN-13 · Escopo e permissões

- Todo dado pertence a um **tenant** e a uma **unidade** (concessão → município → setor).
- Perfis definem **o que** o usuário faz (ver, aprovar contrato, editar metas, exportar, administrar).
- O escopo define **onde** o usuário atua (unidades atribuídas e descendentes).
- Acesso permitido = mesmo tenant **E** perfil tem a permissão **E** unidade no escopo do usuário.
- Totais e indicadores agregados mostram apenas dados das unidades do escopo.
- Sugestão de perfis iniciais [Proposta]: Administrador, Gestor, Analista de contratos, Analista comercial, Campo, Leitura.

## RN-15 · Isolamento por tenant

- Toda tabela de negócio tem `tenant_id`; o banco aplica **Row-Level Security** com `app.tenant_id` definido pela API a partir do token.
- Tenant nunca vem do corpo ou da URL da requisição como fonte de verdade.
- Arquivos (PDFs), cache, filas, jobs e logs são segregados por tenant.
- Acesso a recurso de outro tenant retorna **404**.
- Exportações, mapa e assistente aplicam o mesmo filtro.
- Testes automatizados de isolamento são obrigatórios no CI.

## RN-16 · Administração e perfis

- Perfis do sistema não podem ser editados nem apagados; o tenant pode criar perfis próprios a partir do catálogo de permissões.
- Um usuário pode ter mais de um perfil; a permissão efetiva é a **união** das permissões, limitada pelo escopo.
- Não é permitido remover ou desativar o **último administrador** do tenant.
- Desativar usuário preserva histórico e auditoria; sessões ativas são revogadas.
- Mudanças de perfil, permissão e escopo são **auditadas** e valem na próxima requisição.

## RN-17 · Autenticação

- Senha com hash forte, bloqueio progressivo após falhas, recuperação por e-mail com link de uso único.
- MFA (TOTP) obrigatório para administradores e, se o tenant ligar, para todos; vale na requisição seguinte (ADR 0023).
- Convites expiram e são de uso único.
- Troca de tenant gera novo token e é auditada.

## RN-14 · Competência

- Todos os indicadores são calculados por **mês de competência**.
- O seletor lista apenas competências com carga concluída.
- A série histórica usa as competências disponíveis; meses em que a rede mudou são sinalizados (RN-05).

## RN-18 · Simulação de penalidades (ADR 0035)

- Só penalidades **aprovadas** podem ter regra de cálculo; a base em reais (ex.: faturamento mensal) é informada por
  quem gerencia contratos, porque não vem do contrato.
- Multa de uma aferição: percentual da base × pontos abaixo da meta, ou valor × pontos, ou valor fixo; "por ponto ou
  fração" arredonda os pontos para cima; o teto limita cada aferição. Meta atingida = sem multa.
- A multa é aferida na unidade do item (ou do contrato), no mês do prazo da meta e, depois, a cada mês ou 12 meses.
- Projeção: ritmo constante, rede do tamanho atual (como RN-05), meta aplicável hoje (RN-06) mantida após o prazo.
- O resultado é **estimativa** e nunca substitui a apuração oficial.

## RN-19 · Campanhas e ordens de serviço (ADR 0036)

- A campanha usa os imóveis sem ligação (RN-02) da competência mais recente (RN-14); um imóvel tem no máximo uma OS
  em aberto (planejada, em campo ou reagendada), somadas todas as campanhas.
- Prioridade da OS pelo semáforo da unidade do imóvel (RN-03): abaixo do alerta = alta; atenção = média; demais = baixa.
- A OS só vai para uma equipe que atua na unidade do imóvel (ou acima). Recusa e inviabilidade exigem motivo; "outro"
  exige observação; reagendamento de hoje até 180 dias.
- Conferência: OS executada de ligação nova ou religação é **confirmada** pela primeira carga, a partir do mês da
  execução, que mostra o imóvel ligado; é **divergente** quando a carga do mês seguinte ao da execução já chegou e ele
  continua sem ligação; senão fica aguardando. Uma carga posterior com a ligação desfaz a divergência.
- Divergência abre o alerta "OS executadas sem ligação na carga" (um por campanha), para quem gerencia campanhas.
- Encerrar ou cancelar a campanha cancela as OS ainda em aberto; nada é apagado.

## RN-20 · Catálogo e versões (ADR 0042)

- Código do serviço único por cliente e imutável depois do cadastro. Alterar a definição (nome, descrição, medida, alvo,
  tempo, prazos, veículo, habilidade, conferência pela carga, parâmetros) cria nova versão; mudar só grupo ou situação
  não cria. Versões e parâmetros nunca são alterados nem apagados.
- A OS guarda a versão com que nasceu e o app usa os parâmetros dessa versão. Serviço inativo não aceita OS nova, mas
  as abertas seguem. Grupo com serviço ativo não pode ser inativado.
- Motivo "OUTRO" sempre exige observação. Só serviço em imóvel pode ser conferido pela carga (RN-19).

## RN-21 a RN-27 · Prazo, ações de campo, equipe, logradouro, rota, fila e localização (propostas, doc 10)

Texto completo em [10.7](10-servicos-e-roteirizacao.md#107-regras-de-negócio-propostas-rn-20-a-rn-27); entram em
vigor com os marcos M3 a M6.

