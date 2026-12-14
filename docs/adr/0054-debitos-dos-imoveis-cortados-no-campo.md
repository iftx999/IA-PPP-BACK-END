# 0054 · Débitos dos imóveis cortados, impressos pelo app de campo

**Contexto.** Pedido do usuário em 14/12/2026: quando o agente visita um imóvel cortado por falta de pagamento e o
cliente quer pagar, o agente imprime na hora, numa impressora térmica, o débito com as faturas em aberto, o valor, o
QR Code Pix e o código de barras. Os débitos vêm da concessionária; a chave Pix recebedora da empresa é cadastrada na
Aurora. Decisões do usuário: o Pix e o código de barras **vêm prontos no arquivo**; o comprovante **leva o nome do
titular**; impressora **térmica Bluetooth** (as mais usadas pelas concessionárias: Zebra ZQ520/ZQ521 em ZPL e
Bixolon em ESC/POS, papel de 2" ou 3"; o app escolhe a linguagem pelo nome do aparelho e o agente confirma); o botão aparece **na OS de imóvel com débito**.

**Decisão.**
- **Recebedor Pix** (`recebedor_pix`, V42): por unidade (em geral a concessão), com tipo e chave, nome e cidade do
  recebedor (como saem no Pix) e, opcional, o domínio do PSP que emite os Pix dinâmicos da empresa. Vale o da unidade
  do imóvel ou o da mais próxima acima. Permissão nova `recebedor:gerenciar` (Administrador da empresa); cada troca vai
  para a trilha (`RECEBEDOR_PIX_ALTERADO`).
- **A chave cadastrada protege contra arquivo adulterado.** Na importação, todo Pix do arquivo é conferido: CRC16
  válido, arranjo `br.gov.bcb.pix` e **chave igual à do recebedor** do imóvel (Pix estático) ou **URL no domínio do PSP
  cadastrado** (Pix dinâmico); com valor (tag 54), ele precisa bater com o da fatura. Sem recebedor cadastrado, linha
  com Pix é recusada. Fatura sem Pix no arquivo recebe, na montagem do pacote, um **Pix estático gerado com a chave
  cadastrada** (valor da fatura, identificador `AUR` + matrícula + referência), se houver recebedor.
- **Código de barras:** aceita o de arrecadação (44 dígitos começando por 8, ou a linha digitável de 48) e o boleto
  bancário (44, ou a linha de 47). Os dígitos verificadores são conferidos e, quando o código traz o valor, ele
  precisa bater com o da fatura. Guarda-se o código de 44; a linha digitável é derivada para a impressão.
- **Importação** (`POST /api/v1/debitos`, permissão nova `debito:importar`, Administrador e Gestor de serviços): CSV
  com ";" e uma linha por fatura,
  `matricula;nome_titular;referencia;vencimento;valor;codigo_barras;pix_copia_e_cola` (referência `MM/AAAA`,
  vencimento `DD/MM/AAAA`, valor `1234,56`; Pix opcional). Cada importação **substitui a posição** dos imóveis do
  escopo de quem importa: débito que sumiu do arquivo foi pago ou negociado. Matrícula com qualquer linha recusada
  fica fora inteira (para não imprimir débito incompleto). Arquivo sem nenhuma linha válida é recusado, para não
  apagar tudo por engano. Só imóveis com endereço importado (como o celular, ADR 0052). Resumo em
  `GET /api/v1/debitos`.
- **Nome do titular:** cifrado (AES-256-GCM, mesma chave `AURORA_CHAVE_CONTATOS` da ADR 0052), decifrado só na
  montagem do pacote do dia e no relatório do titular (ADR 0041). Não vai para a web, os logs nem a trilha. Exceção
  à RN-09, registrada na seção 3 do RIPD.
- **Pacote do dia:** cada OS de imóvel com débito leva `debito` (nome, total, posição, recebedor e as faturas com
  código de barras, linha digitável e Pix), só se a pessoa tem `dados_pessoais:ler` na unidade do imóvel. O app
  guarda no SQLCipher, imprime sem sinal e avisa quando a posição tem mais de 3 dias.
- **Impressão:** `POST /api/v1/campo/ordens/{id}/impressoes-de-debito` (id gerado no celular, idempotente; vai pela
  fila do app, então aceita depois da jornada). Guarda quem, quando, o total e quantas faturas (`impressao_de_debito`),
  e a trilha registra `DEBITO_IMPRESSO` sem o nome. A web vê as impressões da OS.

**Consequências.**
- A Aurora não confirma pagamento: a baixa é no sistema da concessionária e aparece na próxima importação. O
  comprovante diz "não vale como quitação".
- Pix dinâmico só é aceito com o domínio do PSP cadastrado; o vencimento dele é do PSP.
- 44 dígitos ITF não cabem na largura de 2" com barras legíveis: o código sai girado 90°, ao longo da bobina, com
  módulo de 0,25 mm (ZPL `^B2R`; ESC/POS como imagem). A leitura pelos apps dos bancos precisa ser conferida numa
  ZQ520/ZQ521 e numa Bixolon reais antes da produção.
- O app fala com a impressora pelo perfil serial Bluetooth (SPP) em código nativo, sem plugin; a impressão em si não
  precisa de sinal, e o registro dela vai numa fila até o servidor receber.
- Pendente com o cliente: aprovação da seção 3 do RIPD (nome do titular e débitos) pelo DPO; formato final do arquivo.
- Testes: unidade (código de barras, linha digitável, BR Code, CRC) e API (importação com recusas, chave divergente,
  substituição, pacote com e sem permissão, impressão idempotente, auditoria sem o nome).
