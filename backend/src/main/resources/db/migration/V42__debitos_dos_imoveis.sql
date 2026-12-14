-- ADR 0054: débitos dos imóveis cortados, impressos pelo app de campo. A concessionária manda as faturas em aberto
-- (com código de barras e, se houver, Pix copia-e-cola); a chave Pix recebedora da empresa é cadastrada aqui e confere
-- os Pix do arquivo. O nome do titular fica cifrado (AES-GCM, chave AURORA_CHAVE_CONTATOS, fora do banco).

INSERT INTO permissao (codigo, descricao) VALUES
    ('debito:importar', 'Importar os débitos dos imóveis cortados (faturas em aberto, código de barras e Pix)'),
    ('recebedor:gerenciar', 'Cadastrar a chave Pix recebedora da empresa, que confere os Pix dos débitos');

-- Recebedor por unidade (em geral a concessão); vale o da unidade do imóvel ou o da mais próxima acima.
CREATE TABLE recebedor_pix (
    tenant_id      uuid NOT NULL REFERENCES tenant (id),
    unidade_id     uuid NOT NULL,
    tipo_chave     text NOT NULL CHECK (tipo_chave IN ('CPF', 'CNPJ', 'EMAIL', 'TELEFONE', 'ALEATORIA')),
    chave          text NOT NULL CHECK (char_length(chave) BETWEEN 1 AND 77),
    -- Como saem no Pix (tags 59 e 60 do BR Code): até 25 e 15 caracteres, sem acento.
    nome           text NOT NULL CHECK (char_length(nome) BETWEEN 1 AND 25),
    cidade         text NOT NULL CHECK (char_length(cidade) BETWEEN 1 AND 15),
    -- Pix dinâmico: domínio do PSP que emite as cobranças da empresa (a URL do Pix tem de estar nele).
    dominio_psp    text CHECK (dominio_psp ~ '^[a-z0-9.-]{3,100}$'),
    atualizado_em  timestamptz NOT NULL DEFAULT now(),
    atualizado_por uuid,
    PRIMARY KEY (tenant_id, unidade_id),
    FOREIGN KEY (tenant_id, unidade_id)     REFERENCES unidade (tenant_id, id),
    FOREIGN KEY (tenant_id, atualizado_por) REFERENCES usuario (tenant_id, id)
);

CREATE TABLE importacao_debito (
    id            uuid PRIMARY KEY,
    tenant_id     uuid NOT NULL REFERENCES tenant (id),
    importado_em  timestamptz NOT NULL DEFAULT now(),
    importado_por uuid NOT NULL,
    linhas        integer NOT NULL CHECK (linhas >= 0),
    imoveis       integer NOT NULL CHECK (imoveis >= 0),
    faturas       integer NOT NULL CHECK (faturas >= 0),
    rejeitadas    integer NOT NULL CHECK (rejeitadas >= 0),
    total         numeric(14, 2) NOT NULL CHECK (total >= 0),
    UNIQUE (tenant_id, id),
    FOREIGN KEY (tenant_id, importado_por) REFERENCES usuario (tenant_id, id)
);

-- Posição do débito de um imóvel: substituída a cada importação.
CREATE TABLE imovel_debito (
    tenant_id      uuid NOT NULL,
    codigo_origem  text NOT NULL,
    importacao_id  uuid NOT NULL,
    nome_cifrado   text NOT NULL CHECK (char_length(nome_cifrado) <= 400),
    total          numeric(12, 2) NOT NULL CHECK (total > 0),
    PRIMARY KEY (tenant_id, codigo_origem),
    FOREIGN KEY (tenant_id, codigo_origem) REFERENCES imovel_endereco (tenant_id, codigo_origem) ON DELETE CASCADE,
    FOREIGN KEY (tenant_id, importacao_id) REFERENCES importacao_debito (tenant_id, id)
);

CREATE TABLE fatura_em_aberto (
    id             uuid PRIMARY KEY,
    tenant_id      uuid NOT NULL,
    codigo_origem  text NOT NULL,
    referencia     date NOT NULL CHECK (extract(day FROM referencia) = 1),
    vencimento     date NOT NULL,
    valor          numeric(12, 2) NOT NULL CHECK (valor > 0),
    codigo_barras  char(44) NOT NULL CHECK (codigo_barras ~ '^[0-9]{44}$'),
    -- Do arquivo, já conferido (CRC e recebedor). Nulo: o pacote gera um estático com a chave cadastrada.
    pix            text CHECK (char_length(pix) <= 512),
    UNIQUE (tenant_id, codigo_origem, codigo_barras),
    FOREIGN KEY (tenant_id, codigo_origem) REFERENCES imovel_debito (tenant_id, codigo_origem) ON DELETE CASCADE
);

CREATE TABLE impressao_de_debito (
    -- Gerado no celular: a mesma impressão reenviada pela fila é reconhecida.
    id             uuid PRIMARY KEY,
    tenant_id      uuid NOT NULL REFERENCES tenant (id),
    os_id          uuid NOT NULL,
    usuario_id     uuid NOT NULL,
    dispositivo_id uuid NOT NULL,
    total          numeric(12, 2) NOT NULL CHECK (total > 0),
    faturas        integer NOT NULL CHECK (faturas > 0),
    ocorrido_em    timestamptz NOT NULL,
    criado_em      timestamptz NOT NULL DEFAULT now(),
    FOREIGN KEY (tenant_id, os_id)          REFERENCES ordem_servico (tenant_id, id),
    FOREIGN KEY (tenant_id, usuario_id)     REFERENCES usuario (tenant_id, id),
    FOREIGN KEY (tenant_id, dispositivo_id) REFERENCES dispositivo (tenant_id, id)
);

CREATE INDEX idx_impressao_de_debito_os ON impressao_de_debito (tenant_id, os_id);

-- Leitura: o recebedor da unidade, das de cima (o agente da cidade vê o da concessão) e das de baixo. Alteração: só
-- dentro do escopo.
ALTER TABLE recebedor_pix ENABLE ROW LEVEL SECURITY;
ALTER TABLE recebedor_pix FORCE ROW LEVEL SECURITY;
CREATE POLICY recebedor_pix_leitura ON recebedor_pix FOR SELECT USING (
    tenant_id = app_tenant() AND unidade_id IN (
        SELECT u.id FROM unidade u, unnest(app_escopos()) e WHERE u.caminho <@ e OR u.caminho @> e));
CREATE POLICY recebedor_pix_inclusao ON recebedor_pix FOR INSERT WITH CHECK (
    tenant_id = app_tenant() AND unidade_id IN (
        SELECT u.id FROM unidade u WHERE u.caminho <@ ANY (app_escopos())));
CREATE POLICY recebedor_pix_alteracao ON recebedor_pix FOR UPDATE USING (
    tenant_id = app_tenant() AND unidade_id IN (
        SELECT u.id FROM unidade u WHERE u.caminho <@ ANY (app_escopos())));
CREATE POLICY recebedor_pix_exclusao ON recebedor_pix FOR DELETE USING (
    tenant_id = app_tenant() AND unidade_id IN (
        SELECT u.id FROM unidade u WHERE u.caminho <@ ANY (app_escopos())));

ALTER TABLE importacao_debito ENABLE ROW LEVEL SECURITY;
ALTER TABLE importacao_debito FORCE ROW LEVEL SECURITY;
CREATE POLICY importacao_debito_do_tenant ON importacao_debito USING (tenant_id = app_tenant());

ALTER TABLE imovel_debito ENABLE ROW LEVEL SECURITY;
ALTER TABLE imovel_debito FORCE ROW LEVEL SECURITY;
CREATE POLICY imovel_debito_pelo_endereco ON imovel_debito USING (
    tenant_id = app_tenant() AND codigo_origem IN (SELECT codigo_origem FROM imovel_endereco));

ALTER TABLE fatura_em_aberto ENABLE ROW LEVEL SECURITY;
ALTER TABLE fatura_em_aberto FORCE ROW LEVEL SECURITY;
CREATE POLICY fatura_em_aberto_pelo_endereco ON fatura_em_aberto USING (
    tenant_id = app_tenant() AND codigo_origem IN (SELECT codigo_origem FROM imovel_endereco));

ALTER TABLE impressao_de_debito ENABLE ROW LEVEL SECURITY;
ALTER TABLE impressao_de_debito FORCE ROW LEVEL SECURITY;
CREATE POLICY impressao_de_debito_pela_os ON impressao_de_debito USING (
    tenant_id = app_tenant() AND os_id IN (SELECT id FROM ordem_servico));

GRANT SELECT, INSERT, UPDATE, DELETE ON recebedor_pix, imovel_debito, fatura_em_aberto TO aurora_app;
GRANT SELECT, INSERT ON importacao_debito, impressao_de_debito TO aurora_app;

-- Clientes existentes (os novos pelo provisionamento).
ALTER TABLE perfil NO FORCE ROW LEVEL SECURITY;
ALTER TABLE perfil_permissao NO FORCE ROW LEVEL SECURITY;

INSERT INTO perfil_permissao (tenant_id, perfil_id, permissao)
SELECT p.tenant_id, p.id, x.permissao
  FROM perfil p
  JOIN (VALUES ('Administrador da empresa', 'debito:importar'),
               ('Administrador do tenant', 'debito:importar'),
               ('Gestor de serviços', 'debito:importar'),
               ('Administrador da empresa', 'recebedor:gerenciar'),
               ('Administrador do tenant', 'recebedor:gerenciar')) AS x (perfil, permissao)
    ON x.perfil = p.nome
 WHERE p.sistema
ON CONFLICT DO NOTHING;

ALTER TABLE perfil FORCE ROW LEVEL SECURITY;
ALTER TABLE perfil_permissao FORCE ROW LEVEL SECURITY;
