package com.buddy.budget.portfolio.data

import android.database.sqlite.SQLiteDatabase
import java.io.File

/** Builds a carteira.db with the real schema and invented numbers. */
object LedgerFixture {

    private const val STAMP = "2026-12-10T09:30:00"

    fun create(file: File, version: Int = 3, fill: Boolean = true): File {
        SQLiteDatabase.openOrCreateDatabase(file, null).use { database ->
            val schema = javaClass.classLoader!!.getResource("carteira_schema.sql")!!.readText()
            schema.split(";").map { it.trim() }.filter { it.isNotEmpty() }.forEach(database::execSQL)
            database.execSQL("INSERT INTO schema_version VALUES ($version, '2026-01-01', 'test')")
            if (fill) fill(database)
            if (version < 3) {
                database.execSQL("DROP VIEW v_ultima_atualizacao")
                database.execSQL("DROP TABLE atualizacoes")
            }
        }
        return file
    }

    private fun fill(database: SQLiteDatabase) {
        database.execSQL("INSERT INTO empresas(ticker, razao_social, fonte) VALUES ('ABCD3', 'Empresa ABCD S.A.', 'x'), ('EFGH4', NULL, 'x'), ('IJKL3', 'Vendida S.A.', 'x')")
        database.execSQL("INSERT INTO notas VALUES (1, '1', '2025-02-03', 'x', NULL, 200, 0, 0, 0, 0, 0, 200, NULL, 'x', NULL, 'x')")

        // The worked example: two purchases, bonus shares, a 1:5 split, a fraction removed and a sale.
        order(database, 1, "2025-02-03", "ABCD3", "C", 10.0, 20.0, note = 1)
        order(database, 2, "2025-08-12", "ABCD3", "C", 10.0, 30.0)
        order(database, 3, "2026-03-02", "EFGH4", "C", 5.0, 40.0)
        order(database, 4, "2024-01-10", "IJKL3", "C", 4.0, 10.0)
        order(database, 5, "2024-06-10", "IJKL3", "V", 4.0, 12.0)
        order(database, 6, "2026-12-05", "ABCD3", "V", 50.0, 6.0)
        database.execSQL(
            "INSERT INTO eventos(id, data, ticker, tipo, quantidade, fator, custo_atribuido_unit, afeta_posicao, fonte) VALUES " +
                "(1, '2025-10-01', 'ABCD3', 'bonificacao', 2, '10%', 10, 1, 'x'), (2, '2026-01-20', 'ABCD3', 'desdobro', 88, '1:5', NULL, 1, 'x'), " +
                "(3, '2026-02-10', 'ABCD3', 'fracao', -0.4, NULL, NULL, 1, 'x')",
        )
        database.execSQL(
            "INSERT INTO atualizacoes VALUES (1, '2026-11-02 08:00:00', NULL, NULL, NULL, 5, 0, 1, 1, 'x', 3, NULL), " +
                "(2, '2026-12-12 19:58:24', '2026-12-05', NULL, NULL, 6, 0, 1, 1, 'x', 3, NULL)",
        )
        val average = 520.0 / 110
        movement(database, "IJKL3", "2024-01-12", "compra", order = 4, quantity = 4.0, cost = 40.0, shares = 4.0, costAfter = 40.0)
        movement(database, "IJKL3", "2024-06-12", "venda", order = 5, quantity = -4.0, cost = -40.0, shares = 0.0, costAfter = 0.0, result = 8.0)
        movement(database, "ABCD3", "2025-02-05", "compra", order = 1, quantity = 10.0, cost = 200.0, shares = 10.0, costAfter = 200.0)
        movement(database, "ABCD3", "2025-08-14", "compra", order = 2, quantity = 10.0, cost = 300.0, shares = 20.0, costAfter = 500.0)
        movement(database, "ABCD3", "2025-10-01", "bonificacao", event = 1, quantity = 2.0, cost = 20.0, shares = 22.0, costAfter = 520.0)
        movement(database, "ABCD3", "2026-01-20", "desdobro", event = 2, quantity = 88.0, cost = 0.0, shares = 110.0, costAfter = 520.0)
        movement(database, "ABCD3", "2026-02-10", "fracao_saida", event = 3, quantity = -0.4, cost = -0.4 * average, shares = 109.6, costAfter = 109.6 * average)
        movement(database, "EFGH4", "2026-03-04", "compra", order = 3, quantity = 5.0, cost = 200.0, shares = 5.0, costAfter = 200.0)
        movement(database, "ABCD3", "2026-12-09", "venda", order = 6, quantity = -50.0, cost = -50 * average, shares = 59.6, costAfter = 59.6 * average, result = 300 - 50 * average)
    }

    private fun order(database: SQLiteDatabase, id: Int, date: String, ticker: String, type: String, quantity: Double, price: Double, note: Int? = null) =
        database.execSQL(
            "INSERT INTO ordens VALUES ($id, '$date', NULL, '$ticker', '${ticker}F', '$type', 'Mercado Fracionário', $quantity, $price, ${quantity * price}, " +
                "${if (note == null) null else 0.0}, ${quantity * price}, 'x', $note, ${if (note == null) 0 else 1}, 'x', NULL)",
        )

    private fun movement(
        database: SQLiteDatabase, ticker: String, date: String, type: String, order: Int? = null, event: Int? = null,
        quantity: Double, cost: Double, shares: Double, costAfter: Double, result: Double? = null,
    ) = database.execSQL(
        "INSERT INTO movimentos_custodia(ticker, data, tipo_mov, ordem_id, evento_id, quantidade, valor_custo, qtd_antes, qtd_apos, custo_apos, " +
            "preco_medio_apos, resultado, comprovada, calculado_em) VALUES ('$ticker', '$date', '$type', $order, $event, $quantity, $cost, ${shares - quantity}, $shares, $costAfter, " +
            "${if (shares > 0) costAfter / shares else null}, $result, ${if (order == null) null else if (order == 1) 1 else 0}, '$STAMP')",
    )
}
