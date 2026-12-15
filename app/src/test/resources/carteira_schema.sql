-- carteira.db schema_version 6. DUAS CAMADAS:
-- (1) DADOS DE ORIGEM: objetos SEM prefixo calc_; vem dos arquivos (extratos, notas, avisos, relatorios B3).
-- (2) DERIVADOS: prefixo calc_ (tabelas) e v_calc_ (views); calculados pelo build_carteira.py a cada geracao; o app so LE; nunca editar.

-- ================= (1) DADOS DE ORIGEM =================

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
 instituicao TEXT NOT NULL,
 nota_id INTEGER REFERENCES notas(id), fonte TEXT NOT NULL, fonte_liquidacao TEXT);

CREATE TABLE eventos(
 id INTEGER PRIMARY KEY, data TEXT NOT NULL, ticker TEXT NOT NULL REFERENCES empresas(ticker),
 tipo TEXT NOT NULL CHECK(tipo IN ('bonificacao','desdobro','grupamento','fracao','leilao_fracao')),
 quantidade REAL NOT NULL, fator TEXT, razao_nova_por_antiga REAL, custo_atribuido_unit REAL, valor REAL, preco_unit REAL,
 data_base TEXT, documento TEXT, fonte TEXT NOT NULL,
 CHECK(tipo<>'bonificacao' OR custo_atribuido_unit IS NOT NULL),
 CHECK(tipo NOT IN ('bonificacao','desdobro') OR razao_nova_por_antiga IS NOT NULL));

CREATE TABLE proventos(
 id INTEGER PRIMARY KEY, ticker TEXT NOT NULL REFERENCES empresas(ticker),
 tipo TEXT NOT NULL CHECK(tipo IN ('dividendo','jcp','rendimento','outro')), tipo_b3 TEXT NOT NULL,
 data_com TEXT, data_pagamento TEXT NOT NULL, quantidade_base REAL NOT NULL CHECK(quantidade_base>0),
 valor_unitario REAL, valor_bruto REAL, ir_retido REAL, valor_liquido REAL NOT NULL CHECK(valor_liquido>=0),
 instituicao TEXT NOT NULL, fonte TEXT NOT NULL, confirmado_por TEXT);

CREATE TABLE alienacoes_fracao(
 evento_leilao_id INTEGER PRIMARY KEY REFERENCES eventos(id), evento_fracao_id INTEGER REFERENCES eventos(id),
 valor_recebido REAL NOT NULL);

CREATE TABLE conferencia_posicao_b3(
 referencia TEXT NOT NULL, ticker TEXT NOT NULL, qtd_b3 REAL NOT NULL, fonte_b3 TEXT NOT NULL, PRIMARY KEY(referencia, ticker));

CREATE TABLE conferencia_proventos_mensal(
 mes TEXT PRIMARY KEY, total_relatorio_b3 REAL NOT NULL, fonte_relatorio TEXT NOT NULL);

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

CREATE VIEW v_ordens AS
 SELECT o.id, o.data_negocio, o.data_liquidacao, o.ticker, e.razao_social, e.cnpj, o.ticker_original, o.tipo, o.mercado,
  o.quantidade, o.preco, o.valor, o.nota_id, n.numero AS nota_numero, n.drive_link AS nota_drive_link, o.instituicao, o.fonte
 FROM ordens o JOIN empresas e ON e.ticker=o.ticker LEFT JOIN notas n ON n.id=o.nota_id;

CREATE VIEW v_entradas_preco_medio AS
 SELECT o.ticker, o.data_negocio AS data, 0 AS ordem_no_dia, o.id AS item_id, 'ordem' AS origem,
  CASE o.tipo WHEN 'C' THEN 'compra' ELSE 'venda' END AS tipo_mov,
  CASE o.tipo WHEN 'C' THEN o.quantidade ELSE -o.quantidade END AS quantidade,
  o.valor AS valor, o.nota_id AS nota_id, NULL AS custo_atribuido_unit
 FROM ordens o
 UNION ALL
 SELECT e.ticker, e.data, 1, e.id, 'evento', e.tipo, e.quantidade, NULL, NULL, e.custo_atribuido_unit
 FROM eventos e WHERE e.tipo<>'leilao_fracao'
 ORDER BY ticker, data, ordem_no_dia, item_id;

CREATE VIEW v_ultima_atualizacao AS
 SELECT * FROM atualizacoes ORDER BY id DESC LIMIT 1;

-- ================= (2) DERIVADOS (calc_*) =================

-- taxas rateadas da nota, custo total e situacao (comprovada por nota) de cada ordem
CREATE TABLE calc_ordens(
 ordem_id INTEGER PRIMARY KEY REFERENCES ordens(id), taxas REAL NOT NULL, custo_total REAL NOT NULL,
 comprovada_por_nota INTEGER NOT NULL CHECK(comprovada_por_nota IN (0,1)), situacao TEXT NOT NULL);

-- preco medio passo a passo: uma linha por entrada de v_entradas_preco_medio (chave: ordem_no_dia + item_id)
CREATE TABLE calc_movimentos_pm(
 seq INTEGER PRIMARY KEY, ticker TEXT NOT NULL REFERENCES empresas(ticker), data TEXT NOT NULL, ordem_no_dia INTEGER NOT NULL CHECK(ordem_no_dia IN (0,1)),
 item_id INTEGER NOT NULL, origem TEXT NOT NULL CHECK(origem IN ('ordem','evento')),
 tipo_mov TEXT NOT NULL CHECK(tipo_mov IN ('compra','venda','bonificacao','desdobro','grupamento','fracao')),
 ordem_id INTEGER REFERENCES ordens(id), evento_id INTEGER REFERENCES eventos(id),
 quantidade REAL NOT NULL, valor_custo REAL NOT NULL, qtd_antes REAL NOT NULL, qtd_apos REAL NOT NULL, custo_antes REAL NOT NULL, custo_apos REAL NOT NULL,
 pm_antes REAL, pm_apos REAL, baixa REAL, valor_alienacao REAL, resultado REAL, comprovada INTEGER, observacao TEXT,
 UNIQUE(ordem_no_dia, item_id), CHECK((origem='ordem' AND ordem_id IS NOT NULL AND evento_id IS NULL) OR (origem='evento' AND evento_id IS NOT NULL AND ordem_id IS NULL)));

-- leilao de fracao: custo baixado da fracao e resultado
CREATE TABLE calc_alienacoes_fracao(
 evento_leilao_id INTEGER PRIMARY KEY REFERENCES eventos(id), ticker TEXT NOT NULL REFERENCES empresas(ticker), data_leilao TEXT NOT NULL, quantidade REAL NOT NULL,
 valor_recebido REAL NOT NULL, custo_baixado REAL, resultado REAL);

-- quantidade, custo e PM em 31/12 de cada ano (parcial = 1 no ano em curso)
CREATE TABLE calc_posicao_anual(
 ticker TEXT NOT NULL REFERENCES empresas(ticker), ano INTEGER NOT NULL, data_posicao TEXT NOT NULL, parcial INTEGER NOT NULL CHECK(parcial IN (0,1)),
 quantidade REAL NOT NULL, custo_total REAL NOT NULL, preco_medio REAL, PRIMARY KEY(ticker, ano));

-- vendas, ganho/perda, isencao de R$ 20 mil, day trade, alerta de DARF 6015 e vencimento estimado (informativo)
CREATE TABLE calc_apuracao_mensal(
 mes TEXT PRIMARY KEY, total_vendas REAL NOT NULL, n_vendas INTEGER NOT NULL, vendas_leilao_fracao REAL NOT NULL,
 total_alienacoes REAL NOT NULL, custo_baixado REAL NOT NULL, ganho_perda_vendas REAL NOT NULL, ganho_perda_leilao_fracao REAL NOT NULL,
 ganho_perda_total REAL NOT NULL, isento_20k INTEGER NOT NULL CHECK(isento_20k IN (0,1)), day_trade INTEGER NOT NULL CHECK(day_trade IN (0,1)),
 darf_devido INTEGER NOT NULL CHECK(darf_devido IN (0,1)), darf_codigo TEXT, darf_vencimento_estimado TEXT, observacao TEXT);

-- posicao calculada x quantidade da B3, com diferenca
CREATE TABLE calc_conferencia_posicao_b3(
 referencia TEXT NOT NULL, ticker TEXT NOT NULL, qtd_calculada REAL NOT NULL, qtd_por_data_negocio REAL NOT NULL, qtd_b3 REAL NOT NULL, diferenca REAL NOT NULL,
 fonte_b3 TEXT NOT NULL, PRIMARY KEY(referencia, ticker));

-- total de proventos do banco x relatorio B3, com diferenca
CREATE TABLE calc_conferencia_proventos_mensal(
 mes TEXT PRIMARY KEY, total_banco REAL NOT NULL, total_relatorio_b3 REAL, diferenca REAL, fonte_relatorio TEXT);

CREATE INDEX ix_calc_mov_ticker ON calc_movimentos_pm(ticker, seq);

-- posicao e preco medio atuais por ticker (ultimo movimento com saldo)
CREATE VIEW v_calc_posicao_atual AS
 SELECT m.ticker, e.razao_social, e.cnpj, m.qtd_apos AS quantidade, m.custo_apos AS custo_total, m.pm_apos AS preco_medio, m.data AS ate_data,
  (SELECT count(*) FROM ordens o WHERE o.ticker=m.ticker) AS n_ordens,
  (SELECT count(*) FROM ordens o WHERE o.ticker=m.ticker AND o.nota_id IS NOT NULL) AS n_ordens_comprovadas
 FROM calc_movimentos_pm m JOIN empresas e ON e.ticker=m.ticker
 WHERE m.qtd_apos>0 AND m.seq=(SELECT max(x.seq) FROM calc_movimentos_pm x WHERE x.ticker=m.ticker) ORDER BY m.ticker;

-- ordens com taxas, custo total e situacao
CREATE VIEW v_calc_ordens AS
 SELECT o.id, o.data_negocio, o.data_liquidacao, o.ticker, e.razao_social, e.cnpj, o.ticker_original, o.tipo, o.mercado,
  o.quantidade, o.preco, o.valor, c.taxas, c.custo_total, c.comprovada_por_nota, c.situacao, o.nota_id,
  n.numero AS nota_numero, n.drive_link AS nota_drive_link, o.instituicao, o.fonte
 FROM ordens o JOIN empresas e ON e.ticker=o.ticker JOIN calc_ordens c ON c.ordem_id=o.id LEFT JOIN notas n ON n.id=o.nota_id;

-- totais de proventos por ticker e ano
CREATE VIEW v_calc_proventos_por_ticker_ano AS
 SELECT ticker, substr(data_pagamento,1,4) AS ano,
  round(sum(CASE WHEN tipo='dividendo' THEN valor_liquido END),2) AS dividendos_liquido,
  round(sum(CASE WHEN tipo='jcp' THEN valor_bruto END),2) AS jcp_bruto,
  round(sum(CASE WHEN tipo='jcp' THEN ir_retido END),2) AS jcp_ir,
  round(sum(CASE WHEN tipo='jcp' THEN valor_liquido END),2) AS jcp_liquido,
  round(sum(CASE WHEN tipo='rendimento' THEN valor_liquido END),2) AS rendimentos_liquido,
  round(sum(CASE WHEN tipo='outro' THEN valor_liquido END),2) AS outros_liquido,
  round(sum(valor_liquido),2) AS total_liquido, count(*) AS n_proventos
 FROM proventos GROUP BY ticker, substr(data_pagamento,1,4) ORDER BY ticker, ano;

