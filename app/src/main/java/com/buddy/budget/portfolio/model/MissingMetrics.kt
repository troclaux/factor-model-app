package com.buddy.budget.portfolio.model

import com.buddy.budget.i18n.tr

/** One metric that could not be obtained: for which ticker, from where, why, and what the calculation did without it. */
data class MissingMetric(
    val ticker: String,
    val metric: String,
    val source: String,
    val reason: String,
    val effect: String,
) {
    val text: String get() = "$ticker · $metric · $source: $reason → $effect"
}

object MissingMetrics {

    private const val FUNDAMENTUS = "Fundamentus"
    private const val YAHOO = "Yahoo Finance"

    fun of(plan: FactorPlan, debug: FactorDebug): List<MissingMetric> =
        indexMomentum(plan, debug) + plan.stocks.flatMap { prices(it, debug) + ratios(it, debug) }

    private fun indexMomentum(plan: FactorPlan, debug: FactorDebug): List<MissingMetric> {
        if (plan.indexMomentum != null) return emptyList()
        val index = FactorBacktest.INDEX
        val reason = debug.priceErrors[index] ?: shortHistory(index, debug)
        return listOf(MissingMetric(index, tr("12-1 return"), YAHOO, reason, tr("no stock gets a momentum score")))
    }

    private fun prices(stock: StockPlan, debug: FactorDebug): List<MissingMetric> {
        val error = debug.priceErrors[stock.ticker]
        return when {
            error != null -> {
                val effect = if (stock.price != null) tr("the price is Fundamentus' previous close and momentum is left out of the score")
                else tr("counted as R$ 0 in your portfolio and gets no new money")
                listOf(MissingMetric(stock.ticker, tr("latest price and 12-1 return"), YAHOO, error, effect))
            }
            stock.momentumReturn == null ->
                listOf(MissingMetric(stock.ticker, tr("12-1 return"), YAHOO, shortHistory(stock.ticker, debug), tr("left out of the score")))
            else -> emptyList()
        }
    }

    private fun shortHistory(ticker: String, debug: FactorDebug) =
        tr("only %d month-end closes, 13 are needed").format(debug.closes[ticker]?.size ?: 0)

    private fun ratios(stock: StockPlan, debug: FactorDebug): List<MissingMetric> {
        val ratios = stock.fundamentals ?: return listOf(
            MissingMetric(
                stock.ticker, tr("all ratios"), FUNDAMENTUS,
                tr("not among the %d stocks it lists (ETF, FII or wrong ticker)").format(debug.fundamentusRows),
                tr("no score and no new money"),
            ),
        )
        fun missing(metric: String, effect: String, vararg columns: String) = MissingMetric(
            stock.ticker, metric, FUNDAMENTUS,
            tr("page shows %s").format(columns.joinToString { column -> "$column = \"${ratios.raw[column] ?: "?"}\"" }),
            effect,
        )
        val leftOut = tr("left out of the score")
        val junk = tr("treated as junk, so it gets no new money")
        // These three have no "missing" value of their own, so the model scores the 0 as if it were real.
        val scoredAsZero = tr("scored as a real 0")
        return listOfNotNull(
            missing("E/P", junk, "P/L").takeIf { ratios.earningsYield == null },
            missing("B/P", leftOut, "P/VP").takeIf { ratios.bookToPrice == null },
            missing("EBIT/EV", leftOut, "EV/EBIT").takeIf { ratios.ebitToEv == null },
            missing("GP/A", leftOut, "Mrg Bruta", "PSR", "P/Ativo").takeIf { ratios.grossProfitToAssets == null },
            missing("ROE", scoredAsZero, "ROE").takeIf { ratios.roe == 0.0 },
            missing("ROIC", scoredAsZero, "ROIC").takeIf { ratios.roic == 0.0 },
            missing(tr("Net debt / equity"), scoredAsZero, "Dív.Líq/ Patrim.").takeIf { ratios.netDebtToEquity == 0.0 },
            missing(tr("Market cap"), leftOut, "P/VP", "Patrim. Líq").takeIf { ratios.marketCap == null },
            missing(tr("Equity"), junk, "Patrim. Líq").takeIf { ratios.equity == 0.0 },
        )
    }
}
