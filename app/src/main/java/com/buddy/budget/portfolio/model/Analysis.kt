package com.buddy.budget.portfolio.model

import java.time.LocalDate
import com.buddy.budget.i18n.tr

data class PortfolioSummary(
    val name: String,
    val weights: Vector,
    val stats: PortfolioStats,
    val marketBeta: Double?,
    val adjustedBeta: Double?,
    /** Share counts as entered; null when the portfolio was entered as weights. */
    val shares: Vector? = null,
)

data class AnalysisResult(
    val tickers: List<String>,
    val riskFreeRate: Double,
    val riskFreeSource: String,
    val allowShort: Boolean,
    val marketProxy: String?,
    val frequency: Frequency,
    val startDate: LocalDate,
    val endDate: LocalDate,
    val observations: Int,
    val expectedReturns: Vector,
    val volatilities: Vector,
    val lastPrices: Vector,
    val tangency: PortfolioSummary,
    val current: PortfolioSummary?,
    val hypothetical: PortfolioSummary?,
    val betasToTangency: Vector,
    val marketBetas: Vector?,
    val adjustedBetas: Vector?,
    val frontier: Frontier,
    val correlation: Matrix,
    val warnings: List<String>,
    /** (μᵢ − rf) / Cov(rᵢ, r_T) per asset; null when shorts are forbidden (the check only holds unconstrained). */
    val tangencyRatios: Vector?,
    val tangencyVerified: Boolean?,
    /** Intermediate values for cross-checking (the CLI's --verbose). */
    val priceDates: List<LocalDate>,
    val assetPrices: Matrix,
    val assetReturns: Matrix,
    val covariance: Matrix,
)

/** Mirrors the CLI pipeline: returns → estimates → tangency → betas → custom portfolios → frontier. */
object Analysis {

    fun run(
        dates: List<LocalDate>,
        prices: Matrix,
        tickers: List<String>,
        marketProxy: String?,
        riskFreeRate: Double,
        riskFreeSource: String,
        allowShort: Boolean,
        frequency: Frequency,
        current: PortfolioInput,
        hypothetical: PortfolioInput,
    ): AnalysisResult {
        val allReturns = PortfolioMath.simpleReturns(prices)
        val assetReturns = Array(allReturns.size) { row -> DoubleArray(tickers.size) { allReturns[row][it] } }
        // A sample covariance from T returns has rank at most T - 1, so it cannot be inverted unless T > assets.
        if (assetReturns.size <= tickers.size) {
            throw IllegalArgumentException(
                tr("Only %d returns for %d assets: the covariance matrix needs more returns than assets. Use a longer period or a higher frequency.")
                    .format(assetReturns.size, tickers.size),
            )
        }
        val (expected, cov) = PortfolioMath.estimateParameters(assetReturns, frequency.periodsPerYear)
        val constantTickers = tickers.filterIndexed { index, _ -> cov[index][index] == 0.0 }
        if (constantTickers.isNotEmpty()) {
            throw IllegalArgumentException(
                tr("No price change in the period for %s, so the covariance matrix cannot be inverted. Remove it or change the period.")
                    .format(constantTickers.joinToString()),
            )
        }
        val lastPrices = prices.last().copyOfRange(0, tickers.size)
        val warnings = mutableListOf<String>()

        val minVarianceReturn = PortfolioMath.minVarianceReturn(expected, cov)
        if (riskFreeRate >= minVarianceReturn) {
            warnings += tr("Risk-free rate (%s) is at or above the minimum-variance portfolio return (%s). The tangency portfolio may not exist or may be degenerate.")
                .format(riskFreeRate.percent(), minVarianceReturn.percent())
        }

        val tangencyWeights = if (allowShort) {
            PortfolioMath.tangencyWeights(expected, cov, riskFreeRate)
        } else {
            PortfolioMath.tangencyWeightsLongOnly(expected, cov, riskFreeRate)
        }

        // The proxy is fetched as an extra last column unless it is already one of the tickers.
        val marketBetas = marketProxy?.let { proxy ->
            val marketIndex = if (proxy in tickers) tickers.indexOf(proxy) else tickers.size
            PortfolioMath.marketBetas(assetReturns, PortfolioMath.column(allReturns, marketIndex))
        }
        val adjustedBetas = marketBetas?.let { PortfolioMath.bloombergAdjust(it) }

        // Portfolio beta is linear in the weights: β_p = Σ wᵢβᵢ.
        fun summarize(name: String, weights: Vector, shares: Vector? = null) = PortfolioSummary(
            name = name,
            weights = weights,
            stats = PortfolioMath.statistics(weights, expected, cov, riskFreeRate),
            marketBeta = marketBetas?.let { PortfolioMath.dot(weights, it) },
            adjustedBeta = adjustedBetas?.let { PortfolioMath.dot(weights, it) },
            shares = shares,
        )

        fun userPortfolio(name: String, input: PortfolioInput): PortfolioSummary? {
            val values = DoubleArray(tickers.size) { parseNumber(input.values[tickers[it]] ?: "") ?: 0.0 }
            if (values.all { it == 0.0 }) return null
            val weights = when (input.mode) {
                InputMode.SHARES -> PortfolioMath.weightsFromShares(values, lastPrices)
                InputMode.WEIGHTS -> {
                    val total = values.sum()
                    if (kotlin.math.abs(total - 100.0) > 0.5) {
                        warnings += tr("%s weights add up to %s%%, not 100%%.").format(tr(name), "%.1f".format(total))
                    }
                    DoubleArray(values.size) { values[it] / 100.0 }
                }
            }
            return summarize(name, weights, values.takeIf { input.mode == InputMode.SHARES })
        }

        tickers.forEachIndexed { index, ticker ->
            if (tangencyWeights[index] < -1e-9) warnings += tr("%s has a short position (%s).").format(ticker, tangencyWeights[index].percent())
        }
        val tangencyRatios = if (allowShort) PortfolioMath.tangencyRatios(tangencyWeights, expected, cov, riskFreeRate) else null

        if (assetReturns.size < 60) {
            warnings += tr("Small sample (%d observations). Estimates may be unreliable.").format(assetReturns.size)
        }

        return AnalysisResult(
            tickers = tickers,
            riskFreeRate = riskFreeRate,
            riskFreeSource = riskFreeSource,
            allowShort = allowShort,
            marketProxy = marketProxy,
            frequency = frequency,
            startDate = dates[1],
            endDate = dates.last(),
            observations = assetReturns.size,
            expectedReturns = expected,
            volatilities = DoubleArray(tickers.size) { kotlin.math.sqrt(cov[it][it]) },
            lastPrices = lastPrices,
            tangency = summarize("Tangency", tangencyWeights),
            current = userPortfolio("My portfolio", current),
            hypothetical = userPortfolio("Hypothetical", hypothetical),
            betasToTangency = PortfolioMath.betasToPortfolio(cov, tangencyWeights),
            marketBetas = marketBetas,
            adjustedBetas = adjustedBetas,
            frontier = PortfolioMath.frontier(expected, cov, allowShort),
            correlation = PortfolioMath.correlationMatrix(assetReturns),
            warnings = warnings,
            tangencyRatios = tangencyRatios,
            tangencyVerified = tangencyRatios?.let { it.max() - it.min() < 1e-8 },
            priceDates = dates,
            assetPrices = Array(prices.size) { row -> prices[row].copyOfRange(0, tickers.size) },
            assetReturns = assetReturns,
            covariance = cov,
        )
    }
}

fun Double.percent(digits: Int = 2): String = "%.${digits}f%%".format(this * 100)

/** Share count without decimals unless it is fractional. */
fun Double.shareCount(): String = if (this % 1.0 == 0.0) "%.0f".format(this) else toString()
