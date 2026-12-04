package com.buddy.budget.portfolio.model

import com.buddy.budget.i18n.tr
import java.time.LocalDateTime

/** The Factors tab's result as plain text, laid out like the portfolio report, for copying and sharing. */
object FactorReport {

    private val rule = "=".repeat(60)

    fun text(plan: FactorPlan, calculatedAt: LocalDateTime): String = buildString {
        val width = plan.stocks.maxOfOrNull { it.ticker.length }?.coerceAtLeast(6)?.plus(2) ?: 8
        fun section(title: String, body: StringBuilder.() -> Unit) {
            appendLine(rule)
            appendLine(title)
            appendLine(rule)
            body()
            appendLine()
        }
        fun field(label: String, value: String) = appendLine("${"$label:".padEnd(26)}$value")

        section(tr("Factor orders")) {
            field(tr("Calculated"), "${calculatedAt.toLocalDate()} ${calculatedAt.toLocalTime()}")
            field(tr("This month's money"), money(plan.investment))
            field(tr("Spent"), money(plan.spent))
            field(tr("Left over"), money(plan.leftover))
            field(tr("Portfolio before"), money(plan.currentValue))
            field(tr("Portfolio after"), money(plan.valueAfter))
            field(tr("Compared against"), tr("%d liquid B3 stocks (≥ R$ 1 million a day)").format(plan.marketSize))
            field(tr("Ibovespa 12-1 return"), plan.indexMomentum?.percent(1) ?: "–")
        }

        section(tr("Buy this month")) {
            val orders = plan.stocks.filter { it.sharesToBuy > 0 }
            if (orders.isEmpty()) appendLine(tr("Nothing to buy: the amount doesn't cover one share of a stock below its target."))
            else {
                appendLine("${tr("Asset").padEnd(width)} ${tr("Shares").padStart(7)} ${tr("Price").padStart(10)} ${tr("Cost").padStart(12)}")
                orders.forEach { stock ->
                    appendLine("${stock.ticker.padEnd(width)} ${stock.sharesToBuy.toString().padStart(7)} ${money(stock.price ?: 0.0).padStart(10)} ${money(stock.cost).padStart(12)}")
                }
            }
        }

        section(tr("Scores (0 to 1 against the liquid B3 market)")) {
            appendLine("${tr("Asset").padEnd(width)} ${tr("Score").padStart(6)} ${"V".padStart(6)} ${"P".padStart(6)} ${"S".padStart(6)} ${"M".padStart(6)}  ${tr("Status")}")
            plan.stocks.forEach { stock ->
                val scores = stock.scores
                appendLine(
                    "${stock.ticker.padEnd(width)} ${score(scores?.composite)} ${score(scores?.value)} ${score(scores?.profitability)} " +
                        "${score(scores?.size)} ${score(scores?.momentum)}  ${statusLabel(stock.status)}",
                )
            }
        }

        section(tr("Ratios behind the scores")) {
            appendLine(
                "${tr("Asset").padEnd(width)} ${"E/P".padStart(7)} ${"B/P".padStart(7)} ${"EBIT/EV".padStart(8)} ${"GP/A".padStart(7)} " +
                    "${"ROE".padStart(7)} ${"ROIC".padStart(7)} ${"ND/E".padStart(6)} ${"12-1".padStart(7)} ${tr("Mkt cap (R$ bn)").padStart(16)}",
            )
            plan.stocks.forEach { stock ->
                val ratios = stock.fundamentals
                appendLine(
                    "${stock.ticker.padEnd(width)} ${ratio(ratios?.earningsYield, 7)} ${ratio(ratios?.bookToPrice, 7)} ${ratio(ratios?.ebitToEv, 8)} " +
                        "${ratio(ratios?.grossProfitToAssets, 7)} ${ratio(ratios?.roe, 7)} ${ratio(ratios?.roic, 7)} " +
                        "${(ratios?.netDebtToEquity?.let { "%.2f".format(it) } ?: "–").padStart(6)} ${ratio(stock.momentumReturn, 7)} " +
                        (ratios?.marketCap?.let { "%,.1f".format(it / 1e9) } ?: "–").padStart(16),
                )
            }
        }

        section(tr("Weights")) {
            appendLine("${tr("Asset").padEnd(width)} ${tr("Held").padStart(8)} ${tr("Value").padStart(12)} ${tr("Now").padStart(7)} ${tr("Target").padStart(7)} ${tr("After").padStart(7)}")
            plan.stocks.forEach { stock ->
                appendLine(
                    "${stock.ticker.padEnd(width)} ${stock.sharesHeld.shareCount().padStart(8)} ${money(stock.sharesHeld * (stock.price ?: 0.0)).padStart(12)} " +
                        "${stock.currentWeight.percent(1).padStart(7)} ${stock.targetWeight.percent(1).padStart(7)} ${stock.weightAfter.percent(1).padStart(7)}",
                )
            }
        }

        val notes = notes(plan)
        if (notes.isNotEmpty()) section(tr("Notes")) { notes.forEach { appendLine("- $it") } }

        section(tr("Data")) {
            dataNotes().forEach { appendLine("- $it") }
        }
    }

    /** Everything the calculation used, to check a result by hand or report a problem. */
    fun debug(plan: FactorPlan, debug: FactorDebug): String = buildString {
        val width = plan.stocks.maxOfOrNull { it.ticker.length }?.coerceAtLeast(6)?.plus(2) ?: 8
        fun section(title: String, body: StringBuilder.() -> Unit) {
            appendLine(rule)
            appendLine(title)
            appendLine(rule)
            body()
            appendLine()
        }

        section(tr("Downloads")) {
            appendLine(tr("Fetched at %s").format(debug.fetchedAt))
            appendLine(tr("Fundamentus: %d rows in %d ms, %d liquid").format(debug.fundamentusRows, debug.fundamentusMillis, plan.marketSize))
            appendLine(tr("Yahoo Finance: %d tickers in %d ms").format(debug.closes.size + debug.priceErrors.size, debug.yahooMillis))
            debug.priceErrors.forEach { (ticker, message) -> appendLine("  ${tr("No prices for %s: %s").format(ticker, message)}") }
        }

        section(tr("Month-end closes (12-1 uses the 2nd-to-last and the 13th-to-last)")) {
            debug.closes.forEach { (ticker, series) ->
                appendLine("$ticker:")
                series.forEach { (date, close) -> appendLine("  $date  ${"%.4f".format(close)}") }
            }
        }

        section(tr("Allocation")) {
            val total = plan.currentValue + plan.investment
            appendLine(tr("Target value = target weight × (portfolio %s + money %s = %s)").format(money(plan.currentValue), money(plan.investment), money(total)))
            appendLine("${tr("Asset").padEnd(width)} ${tr("Price").padStart(10)} ${tr("Value").padStart(12)} ${tr("Target").padStart(12)} ${tr("Gap").padStart(12)} ${tr("Shares").padStart(7)}")
            plan.stocks.forEach { stock ->
                val value = stock.sharesHeld * (stock.price ?: 0.0)
                val target = stock.targetWeight * total
                appendLine(
                    "${stock.ticker.padEnd(width)} ${(stock.price?.let { money(it) } ?: "–").padStart(10)} ${money(value).padStart(12)} " +
                        "${money(target).padStart(12)} ${money(target - value).padStart(12)} ${stock.sharesToBuy.toString().padStart(7)}",
                )
            }
        }

        section(tr("Raw data per stock")) {
            plan.stocks.forEach { stock -> appendLine("${stock.ticker}: ${stock.fundamentals ?: tr("not on Fundamentus")}") }
        }
    }

    /** Why stocks get no new money, one line per stock. */
    fun notes(plan: FactorPlan): List<String> = plan.stocks.filter { it.status != FactorStatus.OK }.map { stock ->
        when (stock.status) {
            FactorStatus.JUNK -> tr("%s: losing money or negative equity, so it gets no new money (the book's \"junk\").").format(stock.ticker)
            else -> tr("%s: not found on Fundamentus (ETF, FII or wrong ticker), so it gets no new money.").format(stock.ticker)
        }
    }

    fun dataNotes(): List<String> = listOf(
        tr("Ratios: Fundamentus screener (trailing 12 months, latest quarterly filing), downloaded fresh on every calculation. Prices: Yahoo Finance's latest price. Momentum: Yahoo Finance month-end closes."),
        tr("Checked against CVM filings: equity, margins and ROE match. Fundamentus' share counts include treasury shares and can lag buybacks, so market cap and P/VP can be a few percent high."),
        tr("Banks have no gross margin, so their profitability uses ROE, ROIC and debt only."),
        tr("This is a tool, not investment advice."),
    )

    fun statusLabel(status: FactorStatus): String = when (status) {
        FactorStatus.OK -> tr("buy list")
        FactorStatus.JUNK -> tr("junk")
        FactorStatus.NO_DATA -> tr("no data")
    }

    fun score(value: Double?) = (value?.let { "%.2f".format(it) } ?: "–").padStart(6)

    private fun ratio(value: Double?, width: Int) = (value?.percent(1) ?: "–").padStart(width)

    private fun money(value: Double) = "%,.2f".format(value)
}
