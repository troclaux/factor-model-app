CREATE TABLE schema_version(
 version INTEGER PRIMARY KEY, aplicado_em TEXT NOT NULL, descricao TEXT NOT NULL);

CREATE TABLE empresas(
 ticker TEXT PRIMARY KEY CHECK(ticker GLOB '[A-Z][A-Z][A-Z][A-Z][0-9]*' AND ticker NOT LIKE '%F'),
 cnpj TEXT CHECK(cnpj IS NULL OR (length(cnpj)=14 AND cnpj NOT GLOB '*[^0-9]*')),
 razao_social TEXT, tipo_acao TEXT, fonte TEXT NOT NULL, observacao TEXT);

CREATE TABLE notas(
 id INTEGER PRIMARY KEY, numero TEXT NOT NULL UNIQUE, data_pregao TEXT NOT NULL, corretora TEXT NOT NULL, cnpj_corretora TEXT,
 valor_operacoes REAL NOT NULL, corretagem REAL NOT NULL, taxa_liquidacao REAL NOT NULL, taxa_registro REAL NOT NULL,
 emolumentos REAL NOT NULL, outras_taxas REAL NOT NULL, valor_liquido REAL NOT NULL, data_liquidacao TEXT,
 arquivo_local TEXT NOT NULL, drive_link TEXT, fonte TEXT NOT NULL);

CREATE TABLE ordens(
 id INTEGER PRIMARY KEY, data_negocio TEXT NOT NULL, data_liquidacao TEXT, ticker TEXT NOT NULL REFERENCES empresas(ticker),
 ticker_original TEXT NOT NULL, tipo TEXT NOT NULL CHECK(tipo IN ('C','V')),
 mercado TEXT NOT NULL CHECK(mercado IN ('Mercado Fracionário','Mercado à Vista')),
 quantidade REAL NOT NULL CHECK(quantidade>0), preco REAL NOT NULL CHECK(preco>0), valor REAL NOT NULL CHECK(valor>0),
 taxas_nota REAL CHECK(taxas_nota IS NULL OR taxas_nota>=0), custo_total REAL NOT NULL, instituicao TEXT NOT NULL,
 nota_id INTEGER REFERENCES notas(id), comprovada_por_nota INTEGER NOT NULL DEFAULT 0 CHECK(comprovada_por_nota IN (0,1)),
 fonte TEXT NOT NULL, fonte_liquidacao TEXT,
 CHECK((nota_id IS NULL AND comprovada_por_nota=0 AND taxas_nota IS NULL) OR (nota_id IS NOT NULL AND comprovada_por_nota=1)));

CREATE TABLE eventos(
 id INTEGER PRIMARY KEY, data TEXT NOT NULL, ticker TEXT NOT NULL REFERENCES empresas(ticker),
 tipo TEXT NOT NULL CHECK(tipo IN ('bonificacao','desdobro','grupamento','fracao','leilao_fracao')),
 quantidade REAL NOT NULL, fator TEXT, custo_atribuido_unit REAL, valor REAL, preco_unit REAL,
 afeta_posicao INTEGER NOT NULL CHECK(afeta_posicao IN (0,1)), data_base TEXT, documento TEXT, fonte TEXT NOT NULL,
 CHECK(tipo<>'bonificacao' OR custo_atribuido_unit IS NOT NULL));

CREATE TABLE proventos(
 id INTEGER PRIMARY KEY, ticker TEXT NOT NULL REFERENCES empresas(ticker),
 tipo TEXT NOT NULL CHECK(tipo IN ('dividendo','jcp','rendimento','outro')), tipo_b3 TEXT NOT NULL,
 data_com TEXT, data_pagamento TEXT NOT NULL, quantidade_base REAL NOT NULL CHECK(quantidade_base>0),
 valor_unitario REAL, valor_bruto REAL, ir_retido REAL, valor_liquido REAL NOT NULL CHECK(valor_liquido>=0),
 instituicao TEXT NOT NULL, fonte TEXT NOT NULL, confirmado_por TEXT);

CREATE TABLE movimentos_custodia(
 id INTEGER PRIMARY KEY, ticker TEXT NOT NULL REFERENCES empresas(ticker), data TEXT NOT NULL,
 tipo_mov TEXT NOT NULL CHECK(tipo_mov IN ('compra','venda','bonificacao','desdobro','grupamento','fracao_saida')),
 ordem_id INTEGER REFERENCES ordens(id), evento_id INTEGER REFERENCES eventos(id),
 quantidade REAL NOT NULL, valor_custo REAL NOT NULL, qtd_antes REAL NOT NULL, qtd_apos REAL NOT NULL,
 custo_apos REAL NOT NULL, preco_medio_antes REAL, preco_medio_apos REAL, valor_alienacao REAL, resultado REAL,
 comprovada INTEGER CHECK(comprovada IS NULL OR comprovada IN (0,1)), observacao TEXT, calculado_em TEXT NOT NULL,
 CHECK((ordem_id IS NULL) <> (evento_id IS NULL)));

CREATE TABLE alienacoes_fracao(
 evento_leilao_id INTEGER PRIMARY KEY REFERENCES eventos(id), evento_fracao_id INTEGER REFERENCES eventos(id),
 ticker TEXT NOT NULL REFERENCES empresas(ticker), data_leilao TEXT NOT NULL, quantidade REAL NOT NULL,
 valor_recebido REAL NOT NULL, custo_baixado REAL, resultado REAL, calculado_em TEXT NOT NULL);

CREATE TABLE posicao_anual(
 ticker TEXT NOT NULL REFERENCES empresas(ticker), ano INTEGER NOT NULL, data_posicao TEXT NOT NULL, parcial INTEGER NOT NULL CHECK(parcial IN (0,1)),
 quantidade REAL NOT NULL, custo_total REAL NOT NULL, preco_medio REAL, calculado_em TEXT NOT NULL, PRIMARY KEY(ticker, ano));

CREATE TABLE apuracao_mensal(
 mes TEXT PRIMARY KEY, total_vendas REAL NOT NULL, n_vendas INTEGER NOT NULL, vendas_leilao_fracao REAL NOT NULL,
 total_alienacoes REAL NOT NULL, custo_baixado REAL NOT NULL, ganho_perda_vendas REAL NOT NULL, ganho_perda_leilao_fracao REAL NOT NULL,
 ganho_perda_total REAL NOT NULL, isento_20k INTEGER NOT NULL CHECK(isento_20k IN (0,1)), day_trade INTEGER NOT NULL CHECK(day_trade IN (0,1)),
 darf_devido INTEGER NOT NULL CHECK(darf_devido IN (0,1)), darf_codigo TEXT, observacao TEXT, calculado_em TEXT NOT NULL);

CREATE TABLE conferencia_posicao_b3(
 referencia TEXT NOT NULL, ticker TEXT NOT NULL, qtd_calculada REAL NOT NULL, qtd_por_data_negocio REAL NOT NULL, qtd_b3 REAL NOT NULL, diferenca REAL NOT NULL,
 fonte_b3 TEXT NOT NULL, calculado_em TEXT NOT NULL, PRIMARY KEY(referencia, ticker));

CREATE TABLE conferencia_proventos_mensal(
 mes TEXT PRIMARY KEY, total_banco REAL NOT NULL, total_relatorio_b3 REAL, diferenca REAL, fonte_relatorio TEXT, calculado_em TEXT NOT NULL);

CREATE TABLE atualizacoes(
 id INTEGER PRIMARY KEY CHECK(id>0),
 executado_em TEXT NOT NULL CHECK(executado_em GLOB '[0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9] [0-9][0-9]:[0-9][0-9]:[0-9][0-9]'),
 ultima_ordem TEXT CHECK(ultima_ordem IS NULL OR ultima_ordem GLOB '[0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]'),
 ultimo_provento TEXT CHECK(ultimo_provento IS NULL OR ultimo_provento GLOB '[0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]'),
 ultima_nota TEXT CHECK(ultima_nota IS NULL OR ultima_nota GLOB '[0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]'),
 n_ordens INTEGER NOT NULL CHECK(n_ordens>=0), n_proventos INTEGER NOT NULL CHECK(n_proventos>=0),
 n_ordens_comprovadas INTEGER NOT NULL CHECK(n_ordens_comprovadas>=0 AND n_ordens_comprovadas<=n_ordens),
 n_notas INTEGER NOT NULL CHECK(n_notas>=0),
 arquivos_fonte TEXT NOT NULL CHECK(arquivos_fonte<>''), schema_version INTEGER NOT NULL CHECK(schema_version>0), observacao TEXT);

CREATE INDEX ix_ordens_ticker_data ON ordens(ticker, data_negocio);

CREATE INDEX ix_ordens_nota ON ordens(nota_id);

CREATE INDEX ix_eventos_ticker_data ON eventos(ticker, data);

CREATE INDEX ix_proventos_ticker_data ON proventos(ticker, data_pagamento);

CREATE INDEX ix_mov_ticker_id ON movimentos_custodia(ticker, id);

CREATE INDEX ix_mov_data ON movimentos_custodia(data);

CREATE VIEW v_ordens AS
 SELECT o.id, o.data_negocio, o.data_liquidacao, o.ticker, e.razao_social, e.cnpj, o.ticker_original, o.tipo, o.mercado,
  o.quantidade, o.preco, o.valor, o.taxas_nota, o.custo_total, o.comprovada_por_nota,
  CASE o.comprovada_por_nota WHEN 1 THEN 'comprovada por nota' ELSE 'não comprovada' END AS situacao,
  n.numero AS nota_numero, n.drive_link AS nota_drive_link, o.instituicao, o.fonte
 FROM ordens o JOIN empresas e ON e.ticker=o.ticker LEFT JOIN notas n ON n.id=o.nota_id;

CREATE VIEW v_preco_medio_atual AS
 SELECT m.ticker, m.qtd_apos AS quantidade, round(m.custo_apos,2) AS custo_total, round(m.preco_medio_apos,4) AS preco_medio,
  (SELECT count(*) FROM ordens o WHERE o.ticker=m.ticker) AS n_ordens,
  (SELECT count(*) FROM ordens o WHERE o.ticker=m.ticker AND o.comprovada_por_nota=1) AS n_comprovadas,
  m.data AS ate_data
 FROM movimentos_custodia m WHERE m.qtd_apos>0 AND m.id=(SELECT max(m2.id) FROM movimentos_custodia m2 WHERE m2.ticker=m.ticker)
 ORDER BY m.ticker;

CREATE VIEW v_historico_preco_medio AS
 SELECT m.id AS seq, m.ticker, m.data, m.tipo_mov, m.quantidade AS qtd_movimento, m.valor_custo, m.qtd_apos AS qtd_acumulada,
  round(m.custo_apos,2) AS custo_acumulado, round(m.preco_medio_apos,4) AS preco_medio_acumulado, m.valor_alienacao, m.resultado,
  m.comprovada, m.ordem_id, m.evento_id, m.observacao
 FROM movimentos_custodia m ORDER BY m.ticker, m.id;

CREATE VIEW v_proventos_por_ticker_ano AS
 SELECT ticker, substr(data_pagamento,1,4) AS ano,
  round(sum(CASE WHEN tipo='dividendo' THEN valor_liquido END),2) AS dividendos_liquido,
  round(sum(CASE WHEN tipo='jcp' THEN valor_bruto END),2) AS jcp_bruto,
  round(sum(CASE WHEN tipo='jcp' THEN ir_retido END),2) AS jcp_ir,
  round(sum(CASE WHEN tipo='jcp' THEN valor_liquido END),2) AS jcp_liquido,
  round(sum(CASE WHEN tipo='rendimento' THEN valor_liquido END),2) AS rendimentos_liquido,
  round(sum(CASE WHEN tipo='outro' THEN valor_liquido END),2) AS outros_liquido,
  round(sum(valor_liquido),2) AS total_liquido, count(*) AS n_proventos
 FROM proventos GROUP BY ticker, substr(data_pagamento,1,4) ORDER BY ticker, ano;

CREATE VIEW v_posicao_anual AS
 SELECT p.ticker, e.razao_social, e.cnpj, p.ano, p.data_posicao, p.parcial, p.quantidade, round(p.custo_total,2) AS custo_total,
  round(p.preco_medio,4) AS preco_medio FROM posicao_anual p JOIN empresas e ON e.ticker=p.ticker ORDER BY p.ano, p.ticker;

CREATE VIEW v_ultima_atualizacao AS
 SELECT * FROM atualizacoes ORDER BY id DESC LIMIT 1;

