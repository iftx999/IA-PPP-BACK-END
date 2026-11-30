# 0041 · Atendimento ao titular (LGPD, art. 18, I e II)

**Contexto.** A Aurora guarda dados pessoais indiretos do morador ligados à matrícula: situação mensal, ponto no mapa,
endereço (ADR 0043), celular cifrado (ADR 0052), ordens de serviço com observações e fotos do imóvel (ADR 0044/0045)
e avisos de chegada por SMS. Quando o titular pede ao encarregado (DPO) do cliente a confirmação e o acesso, alguém
precisa conseguir responder o que a Aurora tem, sem consultar o banco na mão.

**Decisão.**
- Permissão própria `titular:atender` (V30), dada ao perfil de sistema "Administrador da empresa" (V30 pelo nome
  antigo; V41 concede de novo pelo nome atual, para bancos onde a V39 rodou antes). O cliente pode criar um perfil
  só com ela para quem atende o encarregado.
- `POST /api/v1/titulares/relatorio` com `{matricula, protocolo}`: a matrícula vai no corpo, não na URL, para não
  parar em logs de acesso. Devolve situações mensais, localização, endereço, **só o final** do celular, OS (serviço,
  status, prazo, equipe, motivo, observação, resultado) com a lista das fotos recebidas por inteiro, e os avisos de
  chegada. `encontrado: false` é a confirmação negativa (art. 18, I).
- `POST /api/v1/titulares/fotos/{id}` com o mesmo corpo entrega uma foto do relatório, só se for de OS daquela
  matrícula e estiver completa (senão 404, sem dizer se a foto existe).
- Escopo: as consultas passam pelo RLS, então quem atende só vê o que está nas unidades do seu escopo. O atendimento
  de um pedido completo é feito por alguém com escopo no grupo.
- Trilha: cada relatório e cada foto entregue geram `ATENDIMENTO_AO_TITULAR` com o protocolo, a matrícula mascarada e
  as contagens (competências, endereço, contato, OS, fotos, avisos). A trilha não vira uma segunda cópia do dado.
- Só leitura. Correção, anonimização e eliminação (art. 18, III a VI) seguem pelo sistema comercial, que é a origem;
  a Aurora reflete na próxima carga.

**Consequências.**
- Não há nome do morador na Aurora (RN-09); o número inteiro do celular nunca sai (só vai para o provedor de SMS).
- Posições do agente e eventos de execução são dados do empregado, não do morador: ficam fora deste relatório (RIPD,
  seção 1).
- Testes: `TitularApiTest` (relatório completo, foto incompleta e de outra matrícula fora, escopo, confirmação
  negativa, 403/400, trilha sem a matrícula).
