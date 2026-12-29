package com.buddy.budget.portfolio.model

import java.time.LocalDate

/**
 * One B3 stock's ratios. Ratios are decimals (0.25 = 25%); null means not available (e.g. a bank has no
 * gross margin, a loss-maker has no positive earnings yield).
 */
data class StockFundamentals(
    val ticker: String,
    val price: Double,
    val earningsYield: Double?,
    val bookToPrice: Double?,
    val ebitToEv: Double?,
    val grossProfitToAssets: Double?,
    val roe: Double,
    val roic: Double?,
    val netDebtToEquity: Double?,
    val equity: Double,
    val marketCap: Double?,
    /** Average daily traded value over the last two months, in R$. */
    val liquidity: Double,
    /** Market cap / revenue of the last 12 months; null when Fundamentus has no revenue (some banks). */
    val priceToSales: Double? = null,
    /** The source's row as shown on its page, by column name, to see what a missing or odd ratio came from. */
    val raw: Map<String, String> = emptyMap(),
)

enum class FactorStatus { OK, JUNK, NO_DATA }

/** What a calculation downloaded and how long it took, for the debug card and the logs. */
data class FactorDebug(
    val fetchedAt: java.time.LocalDateTime,
    val fundamentusRows: Int,
    val fundamentusMillis: Long,
    val yahooMillis: Long,
    /** Month-end closes (the last one is the latest close) by ticker, oldest first. */
    val closes: Map<String, List<Pair<java.time.LocalDate, Double>>>,
    /** Tickers whose prices could not be fetched, with the error. */
    val priceErrors: Map<String, String>,
    /** Fundamentus' figures against the companies' own filings; null while that is still running. */
    val filings: FilingResults? = null,
)

enum class FactorGroup { VALUE, PROFITABILITY, SIZE }

/** A ratio scored against the liquid market. [of] is null when the stock has no figure for it. */
enum class Metric(val group: FactorGroup, val lowerIsBetter: Boolean, val of: (StockFundamentals) -> Double?) {
    EARNINGS_YIELD(FactorGroup.VALUE, false, { it.earningsYield }),
    BOOK_TO_PRICE(FactorGroup.VALUE, false, { it.bookToPrice }),
    EBIT_TO_EV(FactorGroup.VALUE, false, { it.ebitToEv }),
    GROSS_PROFIT_TO_ASSETS(FactorGroup.PROFITABILITY, false, { it.grossProfitToAssets }),
    ROE(FactorGroup.PROFITABILITY, false, { it.roe }),
    ROIC(FactorGroup.PROFITABILITY, false, { it.roic }),
    NET_DEBT_TO_EQUITY(FactorGroup.PROFITABILITY, true, { it.netDebtToEquity }),
    MARKET_CAP(FactorGroup.SIZE, true, { it.marketCap }),
}

/** One of a stock's ratios and its percentile in the liquid market, where 1 is always the best. */
data class MetricScore(val metric: Metric, val value: Double, val score: Double)

/** Scores in [0, 1]; null when nothing could be measured for that factor. */
data class FactorScores(
    val value: Double?,
    val profitability: Double?,
    val size: Double?,
    val momentum: Double?,
) {
    val composite: Double? = listOfNotNull(value, profitability, size, momentum).takeIf { it.isNotEmpty() }?.average()
}

data class StockPlan(
    val ticker: String,
    val status: FactorStatus,
    val scores: FactorScores?,
    /** The ratios behind the value, profitability and size scores; those without a figure are left out. */
    val metrics: List<MetricScore>,
    /** The ratios the scores came from; null when the data source does not list the stock. */
    val fundamentals: StockFundamentals?,
    /** The stock's 12-1 return; null when its prices could not be fetched. */
    val momentumReturn: Double?,
    val sharesHeld: Double,
    val price: Double?,
    val currentWeight: Double,
    val targetWeight: Double,
    val sharesToBuy: Int,
    val cost: Double,
    val weightAfter: Double,
)

data class FactorPlan(
    val stocks: List<StockPlan>,
    val investment: Double,
    val spent: Double,
    /** How many liquid B3 stocks the scores are compared against. */
    val marketSize: Int,
    /** The Ibovespa's 12-1 return, which momentum is scored against. */
    val indexMomentum: Double?,
    /** Each ratio's median among the liquid stocks. */
    val marketMedians: Map<Metric, Double>,
    /** Market value of the holdings before this month's orders. */
    val currentValue: Double,
) {
    val leftover: Double get() = investment - spent
    val valueAfter: Double get() = currentValue + spent
}

/**
 * The book's multi-factor approach applied to the stocks you hold: score each on value, profitability/quality,
 * size and momentum against the liquid B3 market, tilt target weights toward higher scores, and send this
 * month's money to the stocks furthest below target. Never sells.
 */
object FactorModel {

    private data class Draft(
        val ticker: String,
        val shares: Double,
        val status: FactorStatus,
        val scores: FactorScores?,
        val metrics: List<MetricScore>,
        val price: Double?,
        val fundamentals: StockFundamentals?,
        val momentumReturn: Double?,
    )

    /** Only stocks trading at least this much per day (R$) form the reference market. */
    const val MIN_LIQUIDITY = 1_000_000.0

    /** The month-end closes of the months completed before [today]'s; the current month's latest close is left out. */
    fun completedMonths(closes: List<Pair<LocalDate, Double>>, today: LocalDate): List<Pair<LocalDate, Double>> =
        closes.filter { (date, _) -> date < today.withDayOfMonth(1) }

    /**
     * The two closes 12-1 momentum is measured between, from month-end closes (oldest first): 12 months before the
     * last completed month and one month before it, so a full month is always skipped. Null with under 13 completed months.
     */
    fun momentumWindow(closes: List<Pair<LocalDate, Double>>, today: LocalDate): Pair<Pair<LocalDate, Double>, Pair<LocalDate, Double>>? {
        val completed = completedMonths(closes, today)
        if (completed.size < 13) return null
        return completed[completed.size - 13] to completed[completed.size - 2]
    }

    /** 12-1 momentum: the return over [momentumWindow]. */
    fun momentum12to1(closes: List<Pair<LocalDate, Double>>, today: LocalDate): Double? =
        momentumWindow(closes, today)?.let { (first, last) -> last.second / first.second - 1 }

    /** 0.5 when level with the index, plus the lead as a decimal: 50 points ahead or more is 1, 50 behind or more is 0. */
    fun momentumScore(stockReturn: Double, indexReturn: Double): Double = (0.5 + stockReturn - indexReturn).coerceIn(0.0, 1.0)

    /** Share of [reference] below [value], counting ties as half; 0.5 is the market's median. */
    fun percentile(value: Double, reference: List<Double>): Double {
        if (reference.isEmpty()) return 0.5
        val below = reference.count { it < value }
        val equal = reference.count { it == value }
        return (below + 0.5 * equal) / reference.size
    }

    private fun median(values: List<Double>): Double? {
        if (values.isEmpty()) return null
        val sorted = values.sorted()
        return (sorted[(sorted.size - 1) / 2] + sorted[sorted.size / 2]) / 2
    }

    fun isJunk(stock: StockFundamentals): Boolean = (stock.earningsYield ?: 0.0) <= 0.0 || stock.equity <= 0.0

    /**
     * The most traded share class of each company, so a company with several (PETR3 and PETR4) counts once. B3 codes
     * share their first four letters across a company's classes.
     */
    fun onePerCompany(stocks: List<StockFundamentals>): List<StockFundamentals> =
        stocks.groupBy { it.ticker.take(4) }.values.map { classes -> classes.maxBy { it.liquidity } }

    /**
     * @param holdings share counts by ticker as typed (e.g. "WEGE3.SA").
     * @param market every stock from the data source.
     * @param momentum 12-1 return by ticker as typed; missing when prices could not be fetched.
     * @param indexMomentum the Ibovespa's 12-1 return.
     * @param latestPrices latest prices (Yahoo, live during trading); they win over the data source's previous close.
     */
    fun plan(
        holdings: Map<String, Double>,
        market: List<StockFundamentals>,
        momentum: Map<String, Double>,
        indexMomentum: Double?,
        latestPrices: Map<String, Double>,
        investment: Double,
    ): FactorPlan {
        val reference = onePerCompany(market.filter { it.liquidity >= MIN_LIQUIDITY && it.price > 0 })
        val byTicker = market.associateBy { it.ticker }
        val referenceValues = Metric.entries.associateWith { metric -> reference.mapNotNull(metric.of) }
        val medians = referenceValues.mapNotNull { (metric, values) -> median(values)?.let { metric to it } }.toMap()

        fun scoreOf(metric: Metric, value: Double): Double {
            val values = referenceValues.getValue(metric)
            return if (metric.lowerIsBetter) percentile(-value, values.map { -it }) else percentile(value, values)
        }

        val held = holdings.filterValues { it > 0 }
        val drafts = held.map { (ticker, shares) ->
            val stock = byTicker[ticker.uppercase().removeSuffix(".SA")]
            val price = latestPrices[ticker]?.takeIf { it > 0 } ?: stock?.price?.takeIf { it > 0 }
            val stockMomentum = momentum[ticker]
            val metrics = stock?.let { found ->
                Metric.entries.mapNotNull { metric -> metric.of(found)?.let { MetricScore(metric, it, scoreOf(metric, it)) } }
            }.orEmpty()
            fun groupScore(group: FactorGroup) = metrics.filter { it.metric.group == group }.map { it.score }.takeIf { it.isNotEmpty() }?.average()
            val scores = stock?.let {
                FactorScores(
                    value = groupScore(FactorGroup.VALUE),
                    profitability = groupScore(FactorGroup.PROFITABILITY),
                    size = groupScore(FactorGroup.SIZE),
                    momentum = if (stockMomentum != null && indexMomentum != null) momentumScore(stockMomentum, indexMomentum) else null,
                )
            }
            val status = when {
                stock == null || price == null || scores?.composite == null -> FactorStatus.NO_DATA
                isJunk(stock) -> FactorStatus.JUNK
                else -> FactorStatus.OK
            }
            Draft(ticker, shares, status, scores, metrics, price, stock, stockMomentum)
        }

        // Targets follow the squared score, so a higher score pulls clearly more money than a slightly lower one.
        fun tilt(draft: Draft) = draft.scores!!.composite!!.let { it * it }
        val scoreSum = drafts.filter { it.status == FactorStatus.OK }.sumOf { tilt(it) }
        val currentValues = drafts.associate { it.ticker to it.shares * (it.price ?: 0.0) }
        val currentTotal = currentValues.values.sum()
        val total = currentTotal + investment
        // TODO: consider dividing each target by the stock's volatility (about a year of daily closes) and capping any
        //  one stock's weight (e.g. 25%), spreading the excess over the others, so each holding adds similar risk.
        val targets = drafts.associate { draft ->
            draft.ticker to if (draft.status == FactorStatus.OK && scoreSum > 0) tilt(draft) / scoreSum else 0.0
        }
        val prices = drafts.associate { it.ticker to it.price }

        // Buy one share at a time of the stock furthest below its target value that the remaining cash covers.
        val bought = held.keys.associateWith { 0 }.toMutableMap()
        var cash = investment
        while (true) {
            val next = targets.keys
                .filter { ticker -> targets.getValue(ticker) > 0 && prices[ticker]!! <= cash }
                .map { ticker -> ticker to targets.getValue(ticker) * total - currentValues.getValue(ticker) - bought.getValue(ticker) * prices[ticker]!! }
                .filter { (_, gap) -> gap > 0 }
                .maxByOrNull { (_, gap) -> gap } ?: break
            bought[next.first] = bought.getValue(next.first) + 1
            cash -= prices[next.first]!!
        }
        val spent = investment - cash
        val totalAfter = currentTotal + spent

        val stocks = drafts.map { draft ->
            val cost = bought.getValue(draft.ticker) * (draft.price ?: 0.0)
            StockPlan(
                ticker = draft.ticker,
                status = draft.status,
                scores = draft.scores,
                metrics = draft.metrics,
                fundamentals = draft.fundamentals,
                momentumReturn = draft.momentumReturn,
                sharesHeld = draft.shares,
                price = draft.price,
                currentWeight = if (currentTotal > 0) currentValues.getValue(draft.ticker) / currentTotal else 0.0,
                targetWeight = targets.getValue(draft.ticker),
                sharesToBuy = bought.getValue(draft.ticker),
                cost = cost,
                weightAfter = if (totalAfter > 0) (currentValues.getValue(draft.ticker) + cost) / totalAfter else 0.0,
            )
        }.sortedWith(compareByDescending<StockPlan> { it.status == FactorStatus.OK }.thenByDescending { it.scores?.composite ?: -1.0 })

        return FactorPlan(stocks, investment, spent, reference.size, indexMomentum, medians, currentTotal)
    }
}
