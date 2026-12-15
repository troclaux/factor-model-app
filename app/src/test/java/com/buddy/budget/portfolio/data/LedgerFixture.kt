package com.buddy.budget.portfolio.data

import android.database.sqlite.SQLiteDatabase
import java.io.File

/**
 * Builds a carteira.db with the real schema and invented numbers. The calc_* tables hold what the build script would
 * calculate, worked out by hand from the examples in its specification: the app only reads them.
 */
object LedgerFixture {

    fun create(file: File, version: Int = 6, fill: Boolean = true): File {
        SQLiteDatabase.openOrCreateDatabase(file, null).use { database ->
            val schema = javaClass.classLoader!!.getResource("carteira_schema.sql")!!.readText()
                .lines().filterNot { it.trimStart().startsWith("--") }.joinToString("\n")
            schema.split(";").map { it.trim() }.filter { it.isNotEmpty() }.forEach(database::execSQL)
            database.execSQL("INSERT INTO schema_version VALUES ($version, '2026-01-01', 'test')")
            database.execSQL("PRAGMA user_version = $version")
            if (fill) Filler(database, version).fill()
        }
        return file
    }

    private class Filler(val database: SQLiteDatabase, val version: Int) {
        private var seq = 0
        /** Shares and cost of each stock after its last step, to fill in the "before" columns. */
        private val state = mutableMapOf<String, Pair<Double, Double>>()

        fun fill() {
            database.execSQL(
                "INSERT INTO empresas(ticker, razao_social, fonte) VALUES ('ABCD3', 'Empresa ABCD S.A.', 'x'), ('EFGH3', 'Empresa EFGH S.A.', 'x'), " +
                    "('IJKL3', 'Vendida S.A.', 'x'), ('MNOP3', NULL, 'x')",
            )
            // Fees of 1.40 on 1,000.00 of operations, shared by two orders of 600.00 and 400.00.
            database.execSQL("INSERT INTO notas VALUES (1, '1', '2026-04-01', 'x', NULL, 1000, 1.00, 0.30, 0, 0.10, 0, 998.60, NULL, 'x', 'https://example.com/note-1', 'x')")

            // Orders and events, with the steps of calc_movimentos_pm in the order they happened.
            order(4, "2024-01-10", "IJKL3", "C", 1000.0, 20.0)
            order(5, "2024-06-10", "IJKL3", "V", 1000.0, 25.0)
            order(1, "2025-02-03", "ABCD3", "C", 10.0, 20.0)
            order(2, "2025-08-12", "ABCD3", "C", 10.0, 30.0)
            event(1, "2025-10-01", "ABCD3", "bonificacao", 2.0, factor = "10%", ratio = 0.1, bonusCost = 10.0, document = "Aviso aos acionistas 1")
            event(2, "2026-01-20", "ABCD3", "desdobro", 88.0, factor = "1:5", ratio = 4.0)
            event(3, "2026-02-10", "ABCD3", "fracao", -0.4)
            event(4, "2026-02-20", "ABCD3", "leilao_fracao", 0.4, value = 2.5)
            order(7, "2026-03-02", "EFGH3", "C", 100.0, 10.0)
            order(12, "2026-04-01", "MNOP3", "C", 60.0, 10.0, note = 1)
            order(13, "2026-04-01", "MNOP3", "V", 40.0, 10.0, note = 1)
            order(14, "2026-04-02", "MNOP3", "C", 10.0, 10.0)
            order(8, "2026-04-06", "EFGH3", "V", 40.0, 12.0)
            order(9, "2026-05-04", "EFGH3", "C", 40.0, 15.0)
            event(5, "2026-05-04", "EFGH3", "bonificacao", 10.0, ratio = 0.25, bonusCost = 12.0)
            order(10, "2026-06-01", "EFGH3", "V", 110.0, 13.0)
            order(11, "2026-07-01", "EFGH3", "C", 10.0, 20.0)
            order(6, "2026-12-05", "ABCD3", "V", 50.0, 6.0)

            val average = 520.0 / 110
            val afterFraction = 109.6 * average
            step("IJKL3", "2024-01-10", order = 4, quantity = 1000.0, costChange = 20000.0, shares = 1000.0, cost = 20000.0)
            step("IJKL3", "2024-06-10", order = 5, quantity = -1000.0, costChange = -20000.0, shares = 0.0, cost = 0.0, removed = 20000.0, sale = 25000.0, result = 5000.0, note = "Observação inventada para o teste")
            step("ABCD3", "2025-02-03", order = 1, quantity = 10.0, costChange = 200.0, shares = 10.0, cost = 200.0)
            step("ABCD3", "2025-08-12", order = 2, quantity = 10.0, costChange = 300.0, shares = 20.0, cost = 500.0)
            step("ABCD3", "2025-10-01", event = 1, type = "bonificacao", quantity = 2.0, costChange = 20.0, shares = 22.0, cost = 520.0)
            step("ABCD3", "2026-01-20", event = 2, type = "desdobro", quantity = 88.0, costChange = 0.0, shares = 110.0, cost = 520.0)
            step("ABCD3", "2026-02-10", event = 3, type = "fracao", quantity = -0.4, costChange = -0.4 * average, shares = 109.6, cost = afterFraction, removed = 0.4 * average)
            step("EFGH3", "2026-03-02", order = 7, quantity = 100.0, costChange = 1000.0, shares = 100.0, cost = 1000.0)
            step("MNOP3", "2026-04-01", order = 12, quantity = 60.0, costChange = 600.84, shares = 60.0, cost = 600.84)
            step("MNOP3", "2026-04-01", order = 13, quantity = -40.0, costChange = -400.56, shares = 20.0, cost = 200.28, removed = 400.56, sale = 399.44, result = -1.12)
            step("MNOP3", "2026-04-02", order = 14, quantity = 10.0, costChange = 100.0, shares = 30.0, cost = 300.28)
            step("EFGH3", "2026-04-06", order = 8, quantity = -40.0, costChange = -400.0, shares = 60.0, cost = 600.0, removed = 400.0, sale = 480.0, result = 80.0)
            step("EFGH3", "2026-05-04", order = 9, quantity = 40.0, costChange = 600.0, shares = 100.0, cost = 1200.0)
            step("EFGH3", "2026-05-04", event = 5, type = "bonificacao", quantity = 10.0, costChange = 120.0, shares = 110.0, cost = 1320.0)
            step("EFGH3", "2026-06-01", order = 10, quantity = -110.0, costChange = -1320.0, shares = 0.0, cost = 0.0, removed = 1320.0, sale = 1430.0, result = 110.0)
            step("EFGH3", "2026-07-01", order = 11, quantity = 10.0, costChange = 200.0, shares = 10.0, cost = 200.0)
            step("ABCD3", "2026-12-05", order = 6, quantity = -50.0, costChange = -50 * average, shares = 59.6, cost = afterFraction - 50 * average, removed = 50 * average, sale = 300.0, result = 300 - 50 * average)

            listOf(1, 2, 4, 5, 6, 7, 8, 9, 10, 11, 14).forEach { id -> database.execSQL("INSERT INTO calc_ordens SELECT id, 0, valor, 0, 'não comprovada' FROM ordens WHERE id = $id") }
            database.execSQL("INSERT INTO calc_ordens VALUES (12, 0.84, 600.84, 1, 'comprovada por nota'), (13, 0.56, 399.44, 1, 'comprovada por nota')")

            database.execSQL("INSERT INTO alienacoes_fracao VALUES (4, 3, 2.5)")
            database.execSQL("INSERT INTO calc_alienacoes_fracao VALUES (4, 'ABCD3', '2026-02-20', 0.4, 2.5, ${0.4 * average}, ${2.5 - 0.4 * average})")

            database.execSQL(
                "INSERT INTO calc_posicao_anual VALUES ('ABCD3', 2025, '2025-12-31', 0, 22, 520, ${520.0 / 22}), " +
                    "('ABCD3', 2026, '2026-12-05', 1, 59.6, ${afterFraction - 50 * average}, $average), ('EFGH3', 2026, '2026-12-05', 1, 10, 200, 20), " +
                    "('MNOP3', 2026, '2026-12-05', 1, 30, 300.28, ${300.28 / 30})",
            )

            // An exempt month, one above R$ 20 thousand with a DARF due, and one with day trade.
            database.execSQL(
                "INSERT INTO calc_apuracao_mensal VALUES " +
                    "('2024-06', 25000, 1, 0, 25000, 20000, 5000, 0, 5000, 0, 0, 1, '6015', '2024-07-31', NULL), " +
                    "('2026-02', 0, 0, 2.5, 2.5, ${0.4 * average}, 0, ${2.5 - 0.4 * average}, ${2.5 - 0.4 * average}, 1, 0, 0, NULL, NULL, NULL), " +
                    "('2026-04', 880, 2, 0, 880, 800.56, 78.88, 0, 78.88, 1, 1, 1, '6015', '2026-05-29', 'Compra e venda de MNOP3 em 01/04'), " +
                    "('2026-06', 1430, 1, 0, 1430, 1320, 110, 0, 110, 1, 0, 0, NULL, NULL, NULL), " +
                    "('2026-12', 300, 1, 0, 300, ${50 * average}, ${300 - 50 * average}, 0, ${300 - 50 * average}, 1, 0, 0, NULL, NULL, NULL)",
            )

            // A difference of 0.01 from a truncated fraction, a match, and a month without a B3 report.
            database.execSQL(
                "INSERT INTO calc_conferencia_posicao_b3 VALUES ('2026-02-28', 'ABCD3', 109.6, 109.6, 109.59, 0.01, 'relatorio-fev.pdf'), " +
                    "('2025-12-31', 'ABCD3', 22, 22, 22, 0, 'relatorio-dez.pdf')",
            )
            database.execSQL(
                "INSERT INTO calc_conferencia_proventos_mensal VALUES ('2025-11', 5.0, 5.0, 0, 'relatorio-nov.pdf'), ('2026-03', 8.5, NULL, NULL, NULL), " +
                    "('2026-08', 3.25, 3.25, 0, 'relatorio-ago.pdf')",
            )

            // B3 reports only the net amount, so the gross amount and the tax of JCP are null.
            database.execSQL(
                "INSERT INTO proventos(ticker, tipo, tipo_b3, data_pagamento, quantidade_base, valor_bruto, ir_retido, valor_liquido, instituicao, fonte) VALUES " +
                    "('ABCD3', 'dividendo', 'Dividendo', '2025-11-14', 22, NULL, NULL, 5.0, 'x', 'x'), " +
                    "('ABCD3', 'jcp', 'Juros Sobre Capital Próprio', '2026-03-16', 109.6, NULL, NULL, 8.5, 'x', 'x'), " +
                    "('ABCD3', 'dividendo', 'Dividendo', '2026-08-20', 109.6, NULL, NULL, 3.25, 'x', 'x')",
            )
            database.execSQL(
                "INSERT INTO atualizacoes VALUES (1, '2026-11-02 08:00:00', '2026-10-01', NULL, NULL, 5, 0, 1, 1, 'x', $version, NULL), " +
                    "(2, '2026-12-12 19:58:24', '2026-12-05', NULL, NULL, 14, 3, 2, 1, 'x', $version, NULL)",
            )
        }

        private fun order(id: Int, date: String, ticker: String, type: String, quantity: Double, price: Double, note: Int? = null) =
            database.execSQL(
                "INSERT INTO ordens VALUES ($id, '$date', NULL, '$ticker', '${ticker}F', '$type', 'Mercado Fracionário', $quantity, $price, ${quantity * price}, 'x', $note, 'x', NULL)",
            )

        private fun event(
            id: Int, date: String, ticker: String, type: String, quantity: Double,
            factor: String? = null, ratio: Double? = null, bonusCost: Double? = null, value: Double? = null, document: String? = null,
        ) = database.execSQL(
            "INSERT INTO eventos(id, data, ticker, tipo, quantidade, fator, razao_nova_por_antiga, custo_atribuido_unit, valor, documento, fonte) VALUES " +
                "($id, '$date', '$ticker', '$type', $quantity, ${text(factor)}, $ratio, $bonusCost, $value, ${text(document)}, 'x')",
        )

        private fun step(
            ticker: String, date: String, order: Int? = null, event: Int? = null, type: String? = null, quantity: Double, costChange: Double,
            shares: Double, cost: Double, removed: Double? = null, sale: Double? = null, result: Double? = null, note: String? = null,
        ) {
            val (sharesBefore, costBefore) = state[ticker] ?: (0.0 to 0.0)
            state[ticker] = shares to cost
            val kind = type ?: if (quantity > 0) "compra" else "venda"
            val proven = order?.let { if (it == 12 || it == 13) 1 else 0 }
            database.execSQL(
                "INSERT INTO calc_movimentos_pm VALUES (${++seq}, '$ticker', '$date', ${if (order != null) 0 else 1}, ${order ?: event}, " +
                    "'${if (order != null) "ordem" else "evento"}', '$kind', $order, $event, $quantity, $costChange, $sharesBefore, $shares, $costBefore, $cost, " +
                    "${if (sharesBefore > 0) costBefore / sharesBefore else null}, ${if (shares > 0) cost / shares else null}, $removed, $sale, $result, $proven, ${text(note)})",
            )
        }

        private fun text(value: String?) = value?.let { "'$it'" } ?: "NULL"
    }
}
