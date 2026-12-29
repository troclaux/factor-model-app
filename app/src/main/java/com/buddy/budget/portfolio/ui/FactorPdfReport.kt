package com.buddy.budget.portfolio.ui

import android.content.Context
import com.buddy.budget.i18n.tr
import com.buddy.budget.pdf.PdfWriter
import com.buddy.budget.portfolio.model.FactorDebug
import com.buddy.budget.portfolio.model.FactorPlan
import com.buddy.budget.portfolio.model.FactorReport
import com.buddy.budget.portfolio.model.FilingReport
import com.buddy.budget.portfolio.model.Glossary
import com.buddy.budget.portfolio.model.Metric
import com.buddy.budget.portfolio.model.MissingMetrics
import com.buddy.budget.portfolio.model.percent
import com.buddy.budget.portfolio.model.shareCount
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** The Factors tab's result as a styled A4 PDF: orders, scores, the ratios behind them, weights and allocation pies. */
class FactorPdfReport(
    context: Context,
    private val plan: FactorPlan,
    private val debug: FactorDebug,
) : PdfWriter(context, tr("Buddy · Factor orders")) {

    private val calculatedAt = debug.fetchedAt

    fun writeTo(file: File) {
        startPage()
        header(
            tr("Factor orders"),
            tr("Calculated on %s at %s with Fundamentus data, against %d liquid B3 stocks.")
                .format(calculatedAt.toLocalDate(), calculatedAt.toLocalTime(), plan.marketSize),
        )
        summary()
        missingMetrics()
        filings()
        orders()
        scores()
        ratios()
        why()
        weights()
        allocationPies()
        sources()
        bookNote()
        glossary()
        finish(file)
    }

    private fun summary() {
        section(tr("This month"))
        statTiles(
            listOf(
                tr("This month's money") to money(plan.investment),
                tr("Spent") to money(plan.spent),
                tr("Left over") to money(plan.leftover),
                tr("Portfolio before") to money(plan.currentValue),
                tr("Portfolio after") to money(plan.valueAfter),
                tr("Ibovespa 12-1 return") to (plan.indexMomentum?.percent(1) ?: "–"),
            ),
        )
    }

    private fun missingMetrics() {
        val missing = MissingMetrics.of(plan, debug)
        if (missing.isEmpty()) return
        section(tr("Metrics that could not be obtained"))
        missing.forEach { paragraph("•  ${it.text}", color = ERROR) }
        paragraph(FactorReport.zeroNote())
    }

    private fun filings() {
        section(FilingReport.title())
        FilingReport.warnings(debug.filings).forEach { paragraph("•  $it", color = ERROR) }
        FilingReport.notes(debug.filings).forEach { paragraph(it) }
    }

    private fun orders() {
        section(tr("Buy this month"))
        val orders = plan.stocks.filter { it.sharesToBuy > 0 }
        if (orders.isEmpty()) {
            paragraph(tr("Nothing to buy: the amount doesn't cover one share of a stock below its target."), color = TEXT)
            return
        }
        table(
            headers = listOf(tr("Asset"), tr("Shares"), tr("Price"), tr("Cost")),
            rows = orders.map { listOf(shortTicker(it.ticker), it.sharesToBuy.toString(), money(it.price ?: 0.0), money(it.cost)) } +
                listOf(listOf(tr("Total"), orders.sumOf { it.sharesToBuy }.toString(), "", money(plan.spent))),
            highlightColumn = 1,
        )
    }

    private fun scores() {
        section(tr("Scores (0 to 1 against the liquid B3 market)"))
        paragraph(tr("Scores from 0 to 1 against the liquid B3 market: V value, P profitability/quality, S size (small is higher), M momentum (12-1 return against the Ibovespa, 0.5 is level)."))
        table(
            headers = listOf(tr("Asset"), tr("Score"), "V", "P", "S", "M", tr("Status")),
            rows = plan.stocks.map { stock ->
                val scores = stock.scores
                listOf(shortTicker(stock.ticker)) +
                    listOf(scores?.composite, scores?.value, scores?.profitability, scores?.size, scores?.momentum).map { FactorReport.score(it).trim() } +
                    FactorReport.statusLabel(stock.status)
            },
            highlightColumn = 1,
        )
    }

    private fun ratios() {
        section(tr("Ratios behind the scores"))
        paragraph(tr("Each ratio with its score from 0 to 1 in brackets. The first row is the median of the liquid B3 market."))
        metricTable(listOf(Metric.EARNINGS_YIELD, Metric.BOOK_TO_PRICE, Metric.EBIT_TO_EV, Metric.MARKET_CAP))
        cursor += 8f
        metricTable(listOf(Metric.GROSS_PROFIT_TO_ASSETS, Metric.ROE, Metric.ROIC, Metric.NET_DEBT_TO_EQUITY))
        cursor += 8f
        table(
            headers = listOf(tr("Asset"), "12-1", tr("Equity (R$ bn)"), tr("Liquidity (R$ m/day)")),
            rows = plan.stocks.map { stock ->
                listOf(
                    shortTicker(stock.ticker),
                    stock.momentumReturn?.percent(1) ?: "–",
                    stock.fundamentals?.equity?.let { "%,.1f".format(it / 1e9) } ?: "–",
                    stock.fundamentals?.liquidity?.let { "%,.1f".format(it / 1e6) } ?: "–",
                )
            },
        )
    }

    private fun metricTable(metrics: List<Metric>) = table(
        headers = listOf(tr("Asset")) + metrics.map { FactorReport.metricLabel(it) },
        rows = listOf(listOf(tr("Market median")) + metrics.map { metric -> plan.marketMedians[metric]?.let { FactorReport.metricValue(metric, it) } ?: "–" }) +
            plan.stocks.map { stock ->
                listOf(shortTicker(stock.ticker)) + metrics.map { metric ->
                    stock.metrics.find { it.metric == metric }?.let { "${FactorReport.metricValue(metric, it.value)} (${FactorReport.score(it.score).trim()})" } ?: "–"
                }
            },
    )

    private fun why() {
        section(tr("Why each stock scored as it did"))
        plan.stocks.forEach { stock ->
            // Keep the ticker with at least its first lines.
            ensure(50f)
            paragraph(shortTicker(stock.ticker), size = 10f, color = TEXT, bold = true)
            FactorReport.why(plan, stock).forEach { paragraph("•  $it", color = TEXT) }
            cursor += 4f
        }
    }

    private fun weights() {
        section(tr("Weights"))
        table(
            headers = listOf(tr("Asset"), tr("Held"), tr("Value"), tr("Now"), tr("Target"), tr("After")),
            rows = plan.stocks.map { stock ->
                listOf(
                    shortTicker(stock.ticker),
                    stock.sharesHeld.shareCount(),
                    money(stock.sharesHeld * (stock.price ?: 0.0)),
                    stock.currentWeight.percent(1),
                    stock.targetWeight.percent(1),
                    stock.weightAfter.percent(1),
                )
            },
            highlightColumn = 4,
        )
    }

    /** Value by stock before and after the orders; a stock keeps its color in both pies. */
    private fun allocationPies() {
        section(tr("Allocation by value"))
        val colors = plan.stocks.withIndex().associate { (index, stock) -> shortTicker(stock.ticker) to pieColor(index) }
        listOf(
            tr("Now") to plan.stocks.map { shortTicker(it.ticker) to it.currentWeight },
            tr("After this month's orders") to plan.stocks.map { shortTicker(it.ticker) to it.weightAfter },
        ).forEach { (title, slices) ->
            paragraph(title, size = 11f, color = TEXT, bold = true)
            pie(slices) { label -> colors.getValue(label) }
        }
    }

    private fun sources() {
        section(tr("Where to look each stock up"))
        FactorReport.sources(plan).forEach { paragraph("•  $it", color = TEXT) }
    }

    private fun bookNote() {
        section(tr("How this follows the book"))
        (bookPoints() + FactorReport.dataNotes()).forEach { paragraph("•  $it", color = TEXT) }
    }

    private fun glossary() {
        section(tr("What these numbers mean"))
        Glossary.factors.forEach { entry ->
            val term = staticLayout(entry.term, textPaint(9.5f, TEXT, bold = true), CONTENT_WIDTH)
            val explanation = staticLayout(entry.explanation, textPaint(9f, MUTED), CONTENT_WIDTH)
            // Keep each term with its explanation on the same page.
            ensure((term.height + explanation.height + 10).toFloat())
            drawLayout(term, MARGIN, cursor)
            cursor += term.height + 2f
            drawLayout(explanation, MARGIN, cursor)
            cursor += explanation.height + 8f
        }
    }
}

/** Writes the factor PDF off the main thread, then shares it. */
suspend fun shareFactorPdf(context: Context, plan: FactorPlan, debug: FactorDebug) {
    val file = sharedFile(context, "factor_orders_${debug.fetchedAt.toLocalDate()}.pdf")
    withContext(Dispatchers.Default) { FactorPdfReport(context, plan, debug).writeTo(file) }
    shareFile(context, file, "application/pdf", tr("Share PDF report"))
}
