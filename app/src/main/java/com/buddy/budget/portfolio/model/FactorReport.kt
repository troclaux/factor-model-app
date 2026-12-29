package com.buddy.budget.portfolio.model

import com.buddy.budget.i18n.tr

/** The Factors tab's result as plain text, laid out like the portfolio report, for copying and sharing. */
object FactorReport {

    private val rule = "=".repeat(60)

    /**
     * A report for someone, or an AI, to research the stocks without the app: the results, why each stock scored as it
     * did, the method and where to look. Holdings appear as weights only, never as share counts or amounts.
     */
    fun research(plan: FactorPlan, debug: FactorDebug): String = buildString {
        val calculatedAt = debug.fetchedAt
        val width = plan.stocks.maxOfOrNull { it.ticker.length }?.coerceAtLeast(6)?.plus(2) ?: 8
        fun section(title: String, body: StringBuilder.() -> Unit) {
            appendLine(rule)
            appendLine(title)
            appendLine(rule)
            body()
            appendLine()
        }
        fun field(label: String, value: String) = appendLine("${"$label:".padEnd(26)}$value")

        section(tr("Factor research report")) {
            appendLine(tr("B3 stocks I hold, scored with the factor approach of Berkin and Swedroe's Your Complete Guide to Factor-Based Investing. Each month's money buys more of the stocks furthest below their target weight; nothing is sold."))
            appendLine()
            field(tr("Calculated"), "${calculatedAt.toLocalDate()} ${calculatedAt.toLocalTime()}")
            field(tr("Compared against"), tr("%d liquid B3 stocks (≥ R$ 1 million a day)").format(plan.marketSize))
            field(tr("Ibovespa 12-1 return"), plan.indexMomentum?.percent(1) ?: "–")
        }

        section(tr("What to check for each stock")) {
            researchChecks().forEachIndexed { index, check -> appendLine("${index + 1}. $check") }
        }

        val missing = MissingMetrics.of(plan, debug)
        section(tr("Metrics that could not be obtained")) {
            if (missing.isEmpty()) appendLine(tr("None: every metric of every stock was obtained."))
            else {
                missing.forEach { appendLine("- ${it.text}") }
                appendLine(zeroNote())
            }
        }

        section(FilingReport.title()) {
            FilingReport.warnings(debug.filings).forEach { appendLine("- $it") }
            FilingReport.notes(debug.filings).forEach { appendLine(it) }
        }

        section(tr("Buy this month")) {
            val orders = plan.stocks.filter { it.sharesToBuy > 0 }
            if (orders.isEmpty()) appendLine(tr("Nothing to buy: the amount doesn't cover one share of a stock below its target."))
            else {
                appendLine("${tr("Asset").padEnd(width)} ${tr("Price").padStart(10)} ${tr("% of the money").padStart(16)}")
                orders.forEach { stock ->
                    appendLine("${stock.ticker.padEnd(width)} ${money(stock.price ?: 0.0).padStart(10)} ${(stock.cost / plan.investment).percent(1).padStart(16)}")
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

        section(tr("Weights")) {
            appendLine("${tr("Asset").padEnd(width)} ${tr("Now").padStart(7)} ${tr("Target").padStart(7)} ${tr("After").padStart(7)}")
            plan.stocks.forEach { stock ->
                appendLine(
                    "${stock.ticker.padEnd(width)} ${stock.currentWeight.percent(1).padStart(7)} ${stock.targetWeight.percent(1).padStart(7)} " +
                        stock.weightAfter.percent(1).padStart(7),
                )
            }
        }

        section(tr("Why each stock scored as it did")) {
            append(whyEachStock(plan, debug, plan.stocks))
        }

        section(tr("Data")) {
            dataNotes().forEach { appendLine("- $it") }
        }

        section(tr("What these numbers mean")) {
            appendLine("E/P = 1 / (P/L) · B/P = 1 / (P/VP) · EBIT/EV = 1 / (EV/EBIT) · GP/A = Mrg Bruta × P/Ativo / PSR")
            Glossary.factors.forEach { appendLine("- ${it.term}: ${it.explanation}") }
        }
    }.trimEnd() + "\n"

    /** The on-screen explanation of the scores of [stocks] as text that makes sense on its own, to paste elsewhere. Holds no amounts. */
    fun insights(plan: FactorPlan, debug: FactorDebug, stocks: List<StockPlan> = plan.stocks): String = buildString {
        appendLine(tr("Why each stock scored as it did"))
        appendLine(
            tr("Calculated on %s at %s with Fundamentus data, against %d liquid B3 stocks.")
                .format(debug.fetchedAt.toLocalDate(), debug.fetchedAt.toLocalTime(), plan.marketSize),
        )
        appendLine(tr("Scores from 0 to 1 against the liquid B3 market: V value, P profitability/quality, S size (small is higher), M momentum (12-1 return against the Ibovespa, 0.5 is level)."))
        appendLine()
        append(whyEachStock(plan, debug, stocks))
    }.trimEnd() + "\n"

    /** Each stock's reasons, ratios against the market median, momentum closes and links. */
    private fun whyEachStock(plan: FactorPlan, debug: FactorDebug, stocks: List<StockPlan>): String = buildString {
        stocks.forEach { stock ->
            val scores = stock.scores
            appendLine(
                stock.ticker + if (scores == null) "" else " · ${tr("Score")} ${score(scores.composite).trim()} (V ${score(scores.value).trim()} · " +
                    "P ${score(scores.profitability).trim()} · S ${score(scores.size).trim()} · M ${score(scores.momentum).trim()})",
            )
            why(plan, stock).forEach { appendLine("- $it") }
            if (stock.metrics.isNotEmpty()) {
                appendLine("  ${tr("Metric").padEnd(28)} ${tr("Value").padStart(12)} ${tr("Market median").padStart(18)} ${tr("Score").padStart(6)}")
                stock.metrics.forEach { entry ->
                    val median = plan.marketMedians[entry.metric]?.let { metricValue(entry.metric, it) } ?: "–"
                    appendLine("  ${metricLabel(entry.metric).padEnd(28)} ${metricValue(entry.metric, entry.value).padStart(12)} ${median.padStart(18)} ${score(entry.score)}")
                }
            }
            momentumCloses(stock.ticker, debug)?.let { appendLine("  $it") }
            appendLine(source(stock.ticker).prependIndent("  "))
            appendLine()
        }
        momentumCloses(FactorBacktest.INDEX, debug)?.let { appendLine("${FactorBacktest.INDEX}: $it") }
    }

    private fun researchChecks() = listOf(
        tr("One-off profits or losses in the last 12 months that make E/P, ROE or ROIC look better or worse than the normal business."),
        tr("Debt: size, cost and when it is due. For banks and insurers: capital and credit or underwriting quality."),
        tr("Results and news since the latest quarterly filing that these ratios don't show yet."),
        tr("If it looks cheap, whether there is a reason, such as falling profits, regulation or governance."),
        tr("The metrics listed below as missing, and any ratio that disagrees with the company's own filings."),
    )

    /** What drove a stock's score and target, in a few lines. */
    fun why(plan: FactorPlan, stock: StockPlan): List<String> = buildList {
        note(stock)?.let { add(it) }
        if (stock.metrics.size > 1) {
            fun described(entry: MetricScore) = "${metricLabel(entry.metric)} ${metricValue(entry.metric, entry.value)} (${score(entry.score).trim()})"
            add(tr("Strongest metric: %s. Weakest: %s.").format(described(stock.metrics.maxBy { it.score }), described(stock.metrics.minBy { it.score })))
        }
        if (stock.scores?.momentum != null && stock.momentumReturn != null && plan.indexMomentum != null) {
            val difference = stock.momentumReturn - plan.indexMomentum
            val sentence = if (difference > 0) tr("Momentum: its 12-1 return of %s is %s points above the Ibovespa's, so it scores %s.")
            else tr("Momentum: its 12-1 return of %s is %s points below the Ibovespa's, so it scores %s.")
            add(sentence.format(stock.momentumReturn.percent(1), points(difference), score(stock.scores.momentum).trim()))
        }
        if (stock.status == FactorStatus.OK) {
            val difference = stock.currentWeight - stock.targetWeight
            val sentence = if (difference > 0) tr("Weight: %s of the portfolio, %s points above its target of %s.")
            else tr("Weight: %s of the portfolio, %s points below its target of %s.")
            add(sentence.format(stock.currentWeight.percent(1), points(difference), stock.targetWeight.percent(1)))
        }
        stock.metrics.filter { it.metric.group == FactorGroup.PROFITABILITY }.singleOrNull()?.let {
            add(tr("Caution: profitability rests on %s alone.").format(metricLabel(it.metric)))
        }
        stock.metrics.filter { it.metric.group == FactorGroup.VALUE }.singleOrNull()?.let {
            add(tr("Caution: value rests on %s alone.").format(metricLabel(it.metric)))
        }
    }

    private fun points(difference: Double) = "%.1f".format(kotlin.math.abs(difference) * 100)

    /** The two closes a 12-1 return is calculated from. */
    private fun momentumCloses(ticker: String, debug: FactorDebug): String? {
        val (first, last) = FactorModel.momentumWindow(debug.closes[ticker].orEmpty(), debug.fetchedAt.toLocalDate()) ?: return null
        val (firstDate, firstClose) = first
        val (lastDate, lastClose) = last
        return tr("12-1 closes: %s on %s, %s on %s").format(money(firstClose), firstDate, money(lastClose), lastDate)
    }

    fun metricLabel(metric: Metric): String = when (metric) {
        Metric.EARNINGS_YIELD -> "E/P"
        Metric.BOOK_TO_PRICE -> "B/P"
        Metric.EBIT_TO_EV -> "EBIT/EV"
        Metric.GROSS_PROFIT_TO_ASSETS -> "GP/A"
        Metric.ROE -> "ROE"
        Metric.ROIC -> "ROIC"
        Metric.NET_DEBT_TO_EQUITY -> tr("Net debt / equity")
        Metric.MARKET_CAP -> tr("Mkt cap (R$ bn)")
    }

    fun metricValue(metric: Metric, value: Double): String = when (metric) {
        Metric.NET_DEBT_TO_EQUITY -> "%.2f".format(value)
        Metric.MARKET_CAP -> "%,.1f".format(value / 1e9)
        else -> value.percent(1)
    }

    fun zeroNote() = tr("A 0 on Fundamentus' table nearly always means it has no figure, not that the ratio is zero: banks and insurers have no gross margin, EV/EBIT, ROIC or net debt there. Rarely it is a real value that rounds to 0.")

    /** Each stock's Fundamentus and Yahoo Finance pages. */
    fun sources(plan: FactorPlan): List<String> = plan.stocks.map { "${it.ticker}: ${source(it.ticker)}" }

    private fun source(ticker: String) =
        "https://www.fundamentus.com.br/detalhes.php?papel=${ticker.uppercase().removeSuffix(".SA")} · https://finance.yahoo.com/quote/$ticker"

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

        section(tr("Month-end closes (12-1 uses the 2nd-to-last and the 13th-to-last completed months)")) {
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

    /** Why a stock gets no new money; null when it may. */
    private fun note(stock: StockPlan): String? =
        when {
            stock.status == FactorStatus.OK -> null
            stock.status == FactorStatus.JUNK && stock.fundamentals?.earningsYield == null ->
                tr("%s: Fundamentus shows no P/L, so it can't be told from a company losing money and gets no new money.").format(stock.ticker)
            stock.status == FactorStatus.JUNK -> tr("%s: losing money or negative equity, so it gets no new money (the book's \"junk\").").format(stock.ticker)
            stock.fundamentals != null -> tr("%s: no price from Yahoo Finance or Fundamentus, so it gets no new money.").format(stock.ticker)
            else -> tr("%s: not found on Fundamentus (ETF, FII or wrong ticker), so it gets no new money.").format(stock.ticker)
        }

    fun dataNotes(): List<String> = listOf(
        tr("Ratios: Fundamentus screener (trailing 12 months, latest quarterly filing), downloaded fresh on every calculation. Prices: Yahoo Finance's latest price. Momentum: Yahoo Finance month-end closes."),
        tr("Checked against CVM filings: equity, margins and ROE match. Fundamentus' share counts include treasury shares and can lag buybacks, so market cap and P/VP can be a few percent high."),
        tr("Banks and insurers have no gross margin, ROIC or net debt on Fundamentus, so their profitability uses ROE only."),
        tr("This is a tool, not investment advice."),
    )

    fun statusLabel(status: FactorStatus): String = when (status) {
        FactorStatus.OK -> tr("buy list")
        FactorStatus.JUNK -> tr("junk")
        FactorStatus.NO_DATA -> tr("no data")
    }

    fun score(value: Double?) = (value?.let { "%.2f".format(it) } ?: "–").padStart(6)

    private fun money(value: Double) = "%,.2f".format(value)
}
