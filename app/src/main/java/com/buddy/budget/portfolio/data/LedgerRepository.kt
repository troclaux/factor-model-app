package com.buddy.budget.portfolio.data

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import com.buddy.budget.i18n.tr
import com.buddy.budget.portfolio.model.DividendCheck
import com.buddy.budget.portfolio.model.DividendYear
import com.buddy.budget.portfolio.model.FractionAuction
import com.buddy.budget.portfolio.model.Ledger
import com.buddy.budget.portfolio.model.MonthReport
import com.buddy.budget.portfolio.model.Movement
import com.buddy.budget.portfolio.model.MovementType
import com.buddy.budget.portfolio.model.Position
import com.buddy.budget.portfolio.model.PositionCheck
import com.buddy.budget.portfolio.model.YearPosition
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.time.LocalDate

/**
 * The private copy of carteira.db, the only source of the orders. It is only ever read: importing replaces the whole
 * [file], and the original it came from is never opened for writing.
 */
class LedgerRepository(private val file: File) {

    /** The imported ledger, or null when nothing was imported yet. */
    @Synchronized
    fun load(): Ledger? = if (file.exists()) read(file) else null

    /** Replaces the copy with [source], unless it can't be read: then the earlier copy stays and this throws. */
    @Synchronized
    fun import(source: InputStream): Ledger = replace(source) {}

    /** Whether the copy is exactly [latest], so there is nothing to download. */
    @Synchronized
    fun has(latest: DriveFile): Boolean = file.exists() && matches(file, latest)

    /** Like [import], and also refuses a download that is not exactly the [expected] file. */
    @Synchronized
    fun import(source: InputStream, expected: DriveFile): Ledger = replace(source) { candidate ->
        check(matches(candidate, expected)) { tr("The download from Google Drive was incomplete or corrupted.") }
    }

    private fun replace(source: InputStream, verify: (File) -> Unit): Ledger {
        val candidate = File(file.path + ".new")
        try {
            candidate.outputStream().use { source.copyTo(it) }
            verify(candidate)
            val ledger = read(candidate)
            check(candidate.renameTo(file)) { tr("Could not save the imported file.") }
            return ledger
        } finally {
            SQLiteDatabase.deleteDatabase(candidate)
        }
    }

    companion object {
        /**
         * The oldest schema the app reads: from 6 on the database has what its build script calculated in calc_* tables,
         * and the app does no calculation. Later ones are fine while they keep the tables and columns used here.
         */
        const val OLDEST_SCHEMA = 6

        /** Opens without write access. The error handler does nothing because Android's default one deletes the file. */
        internal fun open(file: File): SQLiteDatabase =
            SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY) { }

        private fun matches(file: File, expected: DriveFile): Boolean {
            if (file.length() != expected.size) return false
            val digest = MessageDigest.getInstance("SHA-256").digest(file.readBytes())
            return digest.joinToString("") { "%02x".format(it) } == expected.sha256
        }

        private fun read(file: File): Ledger {
            try {
                open(file).use { database ->
                    check(database.first("PRAGMA integrity_check") { it.getString(0) } == "ok") { tr("This file is not a valid carteira.db.") }
                    // Both must be recent: nothing else is read from an older database.
                    val version = listOfNotNull(
                        database.first("PRAGMA user_version") { it.getInt(0) },
                        database.first("SELECT max(version) FROM schema_version") { it.getInt(0) },
                    ).minOrNull()
                    check(version != null && version >= OLDEST_SCHEMA) {
                        tr("This database is version %s; the app needs %d or later. Generate or download an up-to-date carteira.db.").format(version ?: "?", OLDEST_SCHEMA)
                    }
                    database.rawQuery("PRAGMA foreign_keys = ON", null).use { it.moveToFirst() }
                    val movements = database.all(MOVEMENTS, ::movement)
                    val held = database.all(POSITIONS, ::position)
                    val sold = database.all(ORDER_COUNTS) { cursor -> cursor.getString(0) to (cursor.getInt(1) to cursor.getInt(2)) }.toMap()
                    return Ledger(
                        movements = movements,
                        positions = held + movements.map { it.ticker to it.company }.distinct().filter { (ticker, _) -> held.none { it.ticker == ticker } }
                            .sortedBy { it.first }
                            .map { (ticker, company) ->
                                val (orders, proven) = sold[ticker] ?: (0 to 0)
                                Position(ticker, company, 0.0, 0.0, null, orders, proven)
                            },
                        updatedOn = database.first("SELECT executado_em FROM v_ultima_atualizacao") { it.getString(0) }?.let(::dateOf),
                        lastOrderOn = database.first("SELECT ultima_ordem FROM v_ultima_atualizacao") { it.getString(0) }?.let(::dateOf),
                        version = version,
                        auctions = database.all(AUCTIONS) { cursor ->
                            FractionAuction(cursor.getString(0), dateOf(cursor.getString(1)), cursor.getDouble(2), cursor.getDouble(3), cursor.number(4), cursor.number(5))
                        },
                        yearPositions = database.all(YEAR_POSITIONS) { cursor ->
                            YearPosition(
                                cursor.getString(0), cursor.text(1), cursor.getInt(2), dateOf(cursor.getString(3)), cursor.getInt(4) == 1,
                                cursor.getDouble(5), cursor.getDouble(6), cursor.number(7),
                            )
                        },
                        dividendYears = database.all(DIVIDEND_YEARS) { cursor ->
                            DividendYear(
                                cursor.getString(0), cursor.getString(1).toInt(), cursor.number(2), cursor.number(3), cursor.number(4), cursor.number(5),
                                cursor.number(6), cursor.number(7), cursor.number(8), cursor.getInt(9),
                            )
                        },
                        months = database.all(MONTHS) { cursor ->
                            MonthReport(
                                cursor.getString(0), cursor.getDouble(1), cursor.getDouble(2), cursor.getInt(3) == 1, cursor.getInt(4) == 1,
                                cursor.getInt(5) == 1, cursor.text(6), cursor.text(7)?.let(::dateOf), cursor.text(8),
                            )
                        },
                        positionChecks = database.all(POSITION_CHECKS) { cursor ->
                            PositionCheck(dateOf(cursor.getString(0)), cursor.getString(1), cursor.getDouble(2), cursor.getDouble(3), cursor.getDouble(4), cursor.getString(5))
                        },
                        dividendChecks = database.all(DIVIDEND_CHECKS) { cursor ->
                            DividendCheck(cursor.getString(0), cursor.getDouble(1), cursor.number(2), cursor.number(3), cursor.text(4))
                        },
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

        private fun <Value> SQLiteDatabase.all(query: String, read: (Cursor) -> Value): List<Value> =
            rawQuery(query, null).use { cursor -> generateSequence { if (cursor.moveToNext()) read(cursor) else null }.toList() }

        private fun Cursor.text(index: Int): String? = if (isNull(index)) null else getString(index)
        private fun Cursor.number(index: Int): Double? = if (isNull(index)) null else getDouble(index)

        /** Each step of each stock's average price, in the order they happened, with what the order or event says. */
        private const val MOVEMENTS = """
            SELECT m.ticker, em.razao_social, m.data, m.tipo_mov, m.quantidade, m.qtd_apos, m.custo_apos, m.pm_apos, m.baixa, m.resultado,
                m.comprovada, m.observacao, o.preco, o.valor, o.taxas, o.custo_total, o.nota_drive_link, ev.fator, ev.custo_atribuido_unit, ev.documento
            FROM calc_movimentos_pm m
            JOIN empresas em ON em.ticker = m.ticker
            LEFT JOIN v_calc_ordens o ON o.id = m.ordem_id
            LEFT JOIN eventos ev ON ev.id = m.evento_id
            ORDER BY m.seq"""

        private const val POSITIONS =
            "SELECT ticker, razao_social, quantidade, custo_total, preco_medio, n_ordens, n_ordens_comprovadas FROM v_calc_posicao_atual ORDER BY ticker"

        /** For stocks no longer held, which the view of current positions leaves out. */
        private const val ORDER_COUNTS = "SELECT ticker, count(*), count(nota_id) FROM ordens GROUP BY ticker"

        private const val AUCTIONS =
            "SELECT ticker, data_leilao, quantidade, valor_recebido, custo_baixado, resultado FROM calc_alienacoes_fracao ORDER BY data_leilao"

        private const val YEAR_POSITIONS = """
            SELECT p.ticker, e.razao_social, p.ano, p.data_posicao, p.parcial, p.quantidade, p.custo_total, p.preco_medio
            FROM calc_posicao_anual p JOIN empresas e ON e.ticker = p.ticker ORDER BY p.ano, p.ticker"""

        private const val DIVIDEND_YEARS = """
            SELECT ticker, ano, dividendos_liquido, jcp_bruto, jcp_ir, jcp_liquido, rendimentos_liquido, outros_liquido, total_liquido, n_proventos
            FROM v_calc_proventos_por_ticker_ano ORDER BY ano, ticker"""

        private const val MONTHS = """
            SELECT mes, total_alienacoes, ganho_perda_total, isento_20k, day_trade, darf_devido, darf_codigo, darf_vencimento_estimado, observacao
            FROM calc_apuracao_mensal ORDER BY mes DESC"""

        private const val POSITION_CHECKS = """
            SELECT referencia, ticker, qtd_calculada, qtd_b3, diferenca, fonte_b3 FROM calc_conferencia_posicao_b3
            WHERE abs(diferenca) > 0.000001 ORDER BY referencia, ticker"""

        private const val DIVIDEND_CHECKS =
            "SELECT mes, total_banco, total_relatorio_b3, diferenca, fonte_relatorio FROM calc_conferencia_proventos_mensal ORDER BY mes"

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
                averageAfter = number("pm_apos"),
                result = number("resultado"),
                proven = number("comprovada")?.let { it == 1.0 },
                factor = text("fator"),
                bonusCost = number("custo_atribuido_unit"),
                fees = number("taxas"),
                costRemoved = number("baixa"),
                note = text("observacao"),
                document = text("documento"),
                noteLink = text("nota_drive_link"),
            )
        }

        private fun position(cursor: Cursor) = Position(
            cursor.getString(0), cursor.text(1), cursor.getDouble(2), cursor.getDouble(3), cursor.number(4), cursor.getInt(5), cursor.getInt(6),
        )
    }
}
