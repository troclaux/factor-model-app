package com.buddy.budget.portfolio.model

import com.buddy.budget.i18n.tr
import java.text.Normalizer
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

/** One line of a statement a company filed with CVM. Dates are ISO; [start] is null on a balance sheet. Values are in R$. */
data class FiledLine(
    /** The quarter or year end the document was filed for; it also restates earlier periods. */
    val filedFor: String,
    val start: String?,
    val end: String,
    val consolidated: Boolean,
    val code: String,
    val description: String,
    val value: Double,
)

enum class FilingFigure {
    EQUITY, REVENUE, PROFIT;

    val label: String get() = when (this) {
        EQUITY -> tr("Equity")
        REVENUE -> tr("12-month revenue")
        PROFIT -> tr("12-month profit")
    }
}

/** A figure on Fundamentus further from the company's own filing than the margin of error. [gap] is a decimal. */
data class FilingWarning(val figure: FilingFigure, val fundamentus: Double, val filed: Double, val gap: Double)

/** How one stock's Fundamentus figures compare with its filings. */
data class FilingCheck(
    val ticker: String,
    val warnings: List<FilingWarning> = emptyList(),
    /** Figures one of the sources doesn't have. */
    val notCompared: List<FilingFigure> = emptyList(),
    /** The quarter Fundamentus still shows and the newer one already filed, when it is behind. */
    val behind: Pair<LocalDate, LocalDate>? = null,
)

/** [error] says why nothing could be compared, e.g. when CVM can't be reached. */
data class FilingResults(val checks: List<FilingCheck>, val error: String? = null)

/** Compares equity and the last 12 months' revenue and profit on Fundamentus with what each company filed with CVM. */
object FilingChecker {

    /** Gaps up to this are normal: the sources classify some lines differently. */
    const val MARGIN = 0.10

    /** A profit close to zero is measured against this share of equity instead, or any gap would look huge. */
    private const val PROFIT_FLOOR = 0.02

    fun check(ticker: String, stock: StockFundamentals, lines: List<FiledLine>): FilingCheck {
        val statements = Statements(lines)
        // Fundamentus takes a while to load a new filing, so the quarter before the latest is accepted too.
        val quarters = statements.quarters().takeLast(2).reversed()
        val quarter = quarters.minByOrNull { date -> statements.equity(date).minOfOrNull { gap(stock.equity, it) } ?: Double.MAX_VALUE }
            ?: return FilingCheck(ticker, notCompared = FilingFigure.entries)
        val equities = statements.equity(quarter)

        val warnings = mutableListOf<FilingWarning>()
        val notCompared = mutableListOf<FilingFigure>()
        /** Fundamentus may follow the consolidated or the parent company's statements, so the closest counts. */
        fun compare(figure: FilingFigure, shown: Double?, filed: List<Double>, floor: Double = 0.0, rounding: Double = 0.0) {
            val closest = filed.minByOrNull { abs((shown ?: 0.0) - it) }
            if (shown == null || closest == null) {
                notCompared += figure
                return
            }
            if (gap(shown, closest, floor) > MARGIN + rounding) {
                warnings += FilingWarning(figure, shown, closest, (shown - closest) / max(abs(closest), floor))
            }
        }
        compare(FilingFigure.EQUITY, stock.equity.takeIf { it != 0.0 }, equities)
        val revenue = if (stock.marketCap != null && stock.priceToSales != null) stock.marketCap / stock.priceToSales else null
        compare(FilingFigure.REVENUE, revenue, statements.lastTwelveMonths(quarter) { it.revenue() }, rounding = revenueRounding(stock))
        compare(
            FilingFigure.PROFIT, (stock.roe * stock.equity).takeIf { stock.equity != 0.0 }, statements.lastTwelveMonths(quarter) { it.profit() },
            floor = PROFIT_FLOOR * (equities.maxOfOrNull { abs(it) } ?: 0.0),
        )
        return FilingCheck(ticker, warnings, notCompared, (quarter to quarters.first()).takeIf { quarter != quarters.first() })
    }

    private fun gap(shown: Double, filed: Double, floor: Double = 0.0): Double =
        if (shown == filed) 0.0 else abs(shown - filed) / max(abs(filed), floor)

    /** Revenue comes from P/VP (two decimals) and PSR (three), so for tiny multiples the rounding alone can exceed the margin. */
    private fun revenueRounding(stock: StockFundamentals): Double =
        0.005 * abs(stock.bookToPrice ?: 0.0) + 0.0005 / abs(stock.priceToSales ?: 1.0)

    /** One company's filed lines, read as equity by date and income by period. */
    private class Statements(lines: List<FiledLine>) {

        private val balances = lines.filter { it.start == null && it.filedFor == it.end }
        private val incomes = lines.filter { it.start != null }

        fun quarters(): List<LocalDate> = balances.map { LocalDate.parse(it.end) }.distinct().sorted()

        /** Equity without minority shareholders, consolidated and of the parent company; a 0 means it was not filled in. */
        fun equity(date: LocalDate): List<Double> = listOf(true, false).mapNotNull { consolidated ->
            val sheet = balances.filter { it.consolidated == consolidated && it.end == date.toString() }
            val total = sheet.firstOrNull { it.code.depth == 1 && plain(it.description).startsWith("patrimonio liquido") } ?: return@mapNotNull null
            // Only the line right under the total: deeper ones, such as dealings with minority shareholders, are not their part.
            val minority = sheet.firstOrNull { it.code.startsWith("${total.code}.") && it.code.depth == 2 && "nao controlador" in plain(it.description) }?.value ?: 0.0
            (total.value - minority).takeIf { total.value != 0.0 }
        }

        /** This year so far + the last full year − the same months of last year; from both kinds of statement. */
        fun lastTwelveMonths(quarter: LocalDate, figure: (List<FiledLine>) -> Double?): List<Double> = listOf(true, false).mapNotNull { preferConsolidated ->
            /** One period's figure as the document of [filedFor] has it. */
            fun filed(start: YearMonth, end: YearMonth, filedFor: YearMonth): Double? {
                val period = incomes.filter {
                    YearMonth.from(LocalDate.parse(it.start)) == start && YearMonth.from(LocalDate.parse(it.end)) == end &&
                        YearMonth.from(LocalDate.parse(it.filedFor)) == filedFor
                }
                val (group, parent) = period.partition { it.consolidated }
                // Some companies leave the consolidated statement at zero when they have no subsidiaries.
                return if (preferConsolidated) figure(group)?.takeIf { it != 0.0 } ?: figure(parent) else figure(parent)
            }
            val end = YearMonth.from(quarter)
            // A quarterly document has the quarter alone and the year so far: the earliest start is the year so far.
            val start = incomes.filter { it.filedFor == quarter.toString() && it.end == quarter.toString() }
                .minOfOrNull { YearMonth.from(LocalDate.parse(it.start)) } ?: return@mapNotNull null
            val yearToDate = filed(start, end, end) ?: return@mapNotNull null
            if (start == end.minusMonths(11)) return@mapNotNull yearToDate
            val yearEnd = start.minusMonths(1)
            val lastYear = filed(start.minusYears(1), yearEnd, yearEnd) ?: return@mapNotNull null
            // As first filed, like the full year: figures restated since then don't add up with it.
            val sameMonths = filed(start.minusYears(1), end.minusYears(1), end.minusYears(1))
                ?: filed(start.minusYears(1), end.minusYears(1), end) ?: return@mapNotNull null
            yearToDate + lastYear - sameMonths
        }
    }

    private fun List<FiledLine>.revenue(): Double? = firstOrNull { it.code == "3.01" }?.value

    /** The parent company's shareholders' part when it was filled in, else the period's total. */
    private fun List<FiledLine>.profit(): Double? {
        val described = map { it to plain(it.description) }
        val owners = described.lastOrNull { (_, text) -> "atribuido" in text && "controladora" in text && "nao control" !in text }?.first?.value
        if (owners != null && owners != 0.0) return owners
        return described.lastOrNull { (line, text) ->
            line.code.depth == 1 && "periodo" in text && ("lucro" in text || "prejuizo" in text)
        }?.first?.value
    }

    /** Whether a filed line is one the check reads; the rest are not kept. */
    fun reads(code: String, description: String): Boolean {
        val text = plain(description)
        return when {
            code.depth > 2 -> false
            code == "3.01" -> true
            code.startsWith("3.") && !code.startsWith("3.99") ->
                ("atribuido" in text && "controladora" in text) || ("periodo" in text && ("lucro" in text || "prejuizo" in text))
            code.startsWith("2.") -> text.startsWith("patrimonio liquido") || "nao controlador" in text
            else -> false
        }
    }

    /** How far below its statement an account is: 1 for "2.03", 2 for "2.03.09". */
    private val String.depth get() = count { it == '.' }

    private val accents = Regex("\\p{M}+")

    /** Lower case without accents. */
    private fun plain(text: String) = Normalizer.normalize(text, Normalizer.Form.NFD).replace(accents, "").lowercase(Locale.ROOT)
}
