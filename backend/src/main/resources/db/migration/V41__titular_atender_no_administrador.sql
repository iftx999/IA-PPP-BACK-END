-- ADR 0041: a V30 dá `titular:atender` ao perfil de administrador procurando o nome antigo ("Administrador do tenant").
-- Em banco onde a V39 (nome novo) rodou antes, a concessão não aconteceu. Concede de novo pelo nome atual; quem já
-- tem fica como está.
ALTER TABLE perfil_permissao NO FORCE ROW LEVEL SECURITY;
ALTER TABLE perfil NO FORCE ROW LEVEL SECURITY;

INSERT INTO perfil_permissao (tenant_id, perfil_id, permissao)
SELECT p.tenant_id, p.id, 'titular:atender'
  FROM perfil p
 WHERE p.sistema AND p.nome IN ('Administrador da empresa', 'Administrador do tenant')
ON CONFLICT DO NOTHING;

ALTER TABLE perfil FORCE ROW LEVEL SECURITY;
ALTER TABLE perfil_permissao FORCE ROW LEVEL SECURITY;
