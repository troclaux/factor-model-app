package com.buddy.budget.portfolio.model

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
)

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
    /** The Ibovespa's 12-1 return, the bar for the momentum score. */
    val indexMomentum: Double?,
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
        val price: Double?,
        val fundamentals: StockFundamentals?,
        val momentumReturn: Double?,
    )

    /** Only stocks trading at least this much per day (R$) form the reference market. */
    const val MIN_LIQUIDITY = 1_000_000.0

    /** 12-1 momentum from month-end closes (oldest first, last = latest close): return from month −12 to month −1. */
    fun momentum12to1(closes: List<Double>): Double? {
        if (closes.size < 13) return null
        return closes[closes.size - 2] / closes[closes.size - 13] - 1
    }

    /** Share of [reference] below [value], counting ties as half; 0.5 is the market's median. */
    fun percentile(value: Double, reference: List<Double>): Double {
        if (reference.isEmpty()) return 0.5
        val below = reference.count { it < value }
        val equal = reference.count { it == value }
        return (below + 0.5 * equal) / reference.size
    }

    fun isJunk(stock: StockFundamentals): Boolean = (stock.earningsYield ?: 0.0) <= 0.0 || stock.equity <= 0.0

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
        val reference = market.filter { it.liquidity >= MIN_LIQUIDITY && it.price > 0 }
        val byTicker = market.associateBy { it.ticker }
        val earningsYields = reference.mapNotNull { it.earningsYield }
        val booksToPrice = reference.mapNotNull { it.bookToPrice }
        val ebitsToEv = reference.mapNotNull { it.ebitToEv }
        val grossProfits = reference.mapNotNull { it.grossProfitToAssets }
        val roes = reference.map { it.roe }
        val roics = reference.mapNotNull { it.roic }
        val lowDebts = reference.mapNotNull { it.netDebtToEquity?.let { debt -> -debt } }
        val smallness = reference.mapNotNull { it.marketCap?.let { cap -> -cap } }

        fun averagePercentile(pairs: List<Pair<Double?, List<Double>>>): Double? =
            pairs.mapNotNull { (value, values) -> value?.let { percentile(it, values) } }.takeIf { it.isNotEmpty() }?.average()

        val held = holdings.filterValues { it > 0 }
        val drafts = held.map { (ticker, shares) ->
            val stock = byTicker[ticker.uppercase().removeSuffix(".SA")]
            val price = latestPrices[ticker]?.takeIf { it > 0 } ?: stock?.price?.takeIf { it > 0 }
            val stockMomentum = momentum[ticker]
            val scores = stock?.let {
                FactorScores(
                    value = averagePercentile(listOf(it.earningsYield to earningsYields, it.bookToPrice to booksToPrice, it.ebitToEv to ebitsToEv)),
                    profitability = averagePercentile(
                        listOf(it.grossProfitToAssets to grossProfits, it.roe to roes, it.roic to roics, it.netDebtToEquity?.let { debt -> -debt } to lowDebts),
                    ),
                    size = averagePercentile(listOf(it.marketCap?.let { cap -> -cap } to smallness)),
                    momentum = if (stockMomentum != null && indexMomentum != null) (if (stockMomentum > indexMomentum) 1.0 else 0.0) else null,
                )
            }
            val status = when {
                stock == null || price == null || scores?.composite == null -> FactorStatus.NO_DATA
                isJunk(stock) -> FactorStatus.JUNK
                else -> FactorStatus.OK
            }
            Draft(ticker, shares, status, scores, price, stock, stockMomentum)
        }

        val scoreSum = drafts.filter { it.status == FactorStatus.OK }.sumOf { it.scores!!.composite!! }
        val currentValues = drafts.associate { it.ticker to it.shares * (it.price ?: 0.0) }
        val currentTotal = currentValues.values.sum()
        val total = currentTotal + investment
        val targets = drafts.associate { draft ->
            draft.ticker to if (draft.status == FactorStatus.OK && scoreSum > 0) draft.scores!!.composite!! / scoreSum else 0.0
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

        return FactorPlan(stocks, investment, spent, reference.size, indexMomentum, currentTotal)
    }
}
