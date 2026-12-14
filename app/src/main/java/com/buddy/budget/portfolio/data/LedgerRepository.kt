package com.buddy.budget.portfolio.data

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import com.buddy.budget.i18n.tr
import com.buddy.budget.portfolio.model.Ledger
import com.buddy.budget.portfolio.model.Movement
import com.buddy.budget.portfolio.model.MovementType
import java.io.File
import java.io.InputStream
import java.time.LocalDate

/**
 * The private copy of carteira.db, the only source of the orders. It is only ever read: importing replaces the whole
 * [file], and the original it came from is never opened for writing.
 */
class LedgerRepository(private val file: File) {

    /** The imported ledger, or null when nothing was imported yet. */
    fun load(): Ledger? = if (file.exists()) read(file) else null

    /** Replaces the copy with [source], unless it can't be read: then the earlier copy stays and this throws. */
    fun import(source: InputStream): Ledger {
        val candidate = File(file.path + ".new")
        try {
            candidate.outputStream().use { source.copyTo(it) }
            val ledger = read(candidate)
            check(candidate.renameTo(file)) { tr("Could not save the imported file.") }
            return ledger
        } finally {
            SQLiteDatabase.deleteDatabase(candidate)
        }
    }

    companion object {
        /** The oldest schema the app reads. Later ones are fine while they keep the tables and columns used here. */
        const val OLDEST_SCHEMA = 2

        /** Opens without write access. The error handler does nothing because Android's default one deletes the file. */
        internal fun open(file: File): SQLiteDatabase =
            SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY) { }

        private fun read(file: File): Ledger {
            try {
                open(file).use { database ->
                    val version = database.first("SELECT max(version) FROM schema_version") { it.getInt(0) }
                    check(version != null && version >= OLDEST_SCHEMA) {
                        tr("This database is version %s; the app needs %d or later. Generate or download an up-to-date carteira.db.").format(version ?: "?", OLDEST_SCHEMA)
                    }
                    return Ledger(
                        movements = database.rawQuery(MOVEMENTS, null).use { cursor ->
                            generateSequence { if (cursor.moveToNext()) movement(cursor) else null }.toList()
                        },
                        // Version 2 has no log of updates, only when each movement was calculated.
                        updatedOn = database.first(
                            if (version >= 3) "SELECT executado_em FROM v_ultima_atualizacao" else "SELECT max(calculado_em) FROM movimentos_custodia",
                        ) { it.getString(0) }?.let(::dateOf),
                        lastOrderOn = database.first("SELECT max(data_negocio) FROM ordens") { it.getString(0) }?.let(::dateOf),
                    )
                }
            } catch (exception: SQLiteException) {
                throw IllegalStateException(tr("This file is not a valid carteira.db."), exception)
            }
        }

        /** The day of an ISO date or timestamp. */
        private fun dateOf(text: String): LocalDate = LocalDate.parse(text.take(10))

        private fun <Value> SQLiteDatabase.first(query: String, read: (Cursor) -> Value): Value? =
            rawQuery(query, null).use { cursor -> if (cursor.moveToFirst() && !cursor.isNull(0)) read(cursor) else null }

        private const val MOVEMENTS = """
            SELECT m.ticker, e.razao_social, coalesce(o.data_negocio, m.data) AS data, m.tipo_mov, m.quantidade,
                o.preco, o.valor, o.custo_total, m.qtd_apos, m.custo_apos, m.preco_medio_apos, m.resultado, m.comprovada,
                ev.fator, ev.custo_atribuido_unit
            FROM movimentos_custodia m
            JOIN empresas e ON e.ticker = m.ticker
            LEFT JOIN ordens o ON o.id = m.ordem_id
            LEFT JOIN eventos ev ON ev.id = m.evento_id
            ORDER BY m.id"""

        private fun movement(cursor: Cursor): Movement {
            fun text(column: String) = cursor.getColumnIndexOrThrow(column).let { if (cursor.isNull(it)) null else cursor.getString(it) }
            fun number(column: String) = cursor.getColumnIndexOrThrow(column).let { if (cursor.isNull(it)) null else cursor.getDouble(it) }
            val code = text("tipo_mov")
            return Movement(
                ticker = text("ticker")!!,
                company = text("razao_social"),
                date = dateOf(text("data")!!),
                type = MovementType.entries.first { it.code == code },
                quantity = number("quantidade")!!,
                price = number("preco"),
                total = number("valor"),
                cost = number("custo_total"),
                sharesAfter = number("qtd_apos")!!,
                costAfter = number("custo_apos")!!,
                averageAfter = number("preco_medio_apos"),
                result = number("resultado"),
                proven = number("comprovada")?.let { it == 1.0 },
                factor = text("fator"),
                bonusCost = number("custo_atribuido_unit"),
            )
        }
    }
}
