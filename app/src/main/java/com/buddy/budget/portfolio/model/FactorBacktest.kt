package com.buddy.budget.portfolio.model

import com.buddy.budget.i18n.tr
import java.time.LocalDate

/**
 * Buys typed by hand in earlier versions. The orders now come from the [Ledger]: these are only kept so they are not
 * lost, and their first date is where the comparison starts by default.
 */
data class FactorRecord(
    /** ISO date (yyyy-MM-dd) of the buys. */
    val date: String = "",
    val investment: Double = 0.0,
    /** Shares bought by ticker. */
    val shares: Map<String, Int> = emptyMap(),
    /** Money spent by ticker (shares × price). */
    val spent: Map<String, Double> = emptyMap(),
    /** Each held stock's weight before the buys, for the proportional alternative. */
    val weightsBefore: Map<String, Double> = emptyMap(),
)

/** The purchases of one day, by ticker. */
data class PurchaseDay(
    val date: LocalDate,
    val shares: Map<String, Double>,
    /** Money spent, with the fees the database knows. */
    val spent: Map<String, Double>,
    /** Shares of every stock held before these purchases, for the alternatives. */
    val heldBefore: Map<String, Double>,
)

/** What the same money would be worth today under each way of investing it. */
enum class Strategy(val englishLabel: String) {
    ACTUAL("Your purchases"),
    INDEX("Ibovespa"),
    EQUAL("Equal split"),
    PROPORTIONAL("Proportional to holdings");

    /** The label in the app's language. */
    val label: String get() = tr(englishLabel)
}

data class StrategyResult(val strategy: Strategy, val invested: Double, val value: Double) {
    val gain: Double get() = if (invested > 0) value / invested - 1 else 0.0
}

data class FactorComparison(
    val results: List<StrategyResult>,
    /** Tickers without prices, counted as cash (no gain or loss). */
    val missing: Set<String>,
    /** Why prices could not be fetched, by ticker. */
    val errors: Map<String, String> = emptyMap(),
)

object FactorBacktest {

    const val INDEX = "^BVSP"

    /** The purchases in [movements] from [since] on, grouped by day, with tickers as Yahoo names them. */
    fun purchaseDays(movements: List<Movement>, since: LocalDate): List<PurchaseDay> =
        movements.withIndex().filter { (_, movement) -> movement.type == MovementType.BUY && movement.date >= since }
            .groupBy { (_, movement) -> movement.date }.toSortedMap()
            .map { (date, purchases) ->
                val before = movements.take(purchases.first().index)
                val byTicker = purchases.map { it.value }.groupBy { it.ticker + ".SA" }
                PurchaseDay(
                    date = date,
                    shares = byTicker.mapValues { (_, bought) -> bought.sumOf { it.quantity } },
                    spent = byTicker.mapValues { (_, bought) -> bought.sumOf { it.cost ?: 0.0 } },
                    heldBefore = before.associate { it.ticker + ".SA" to it.sharesAfter }.filterValues { it > 0 },
                )
            }

    /**
     * Values every day's purchases today under each strategy. [growth] is the adjusted close today divided by the
     * adjusted close on that date (so dividends count), or null when unknown. [closeThatDay] is the price the stock
     * closed at on that date. Your actual buys are the shares you bought, so paying less than the close is a gain from
     * day one; the alternatives invest the same money at the close, in fractions of shares, in the stocks you held
     * that day or bought on it.
     */
    fun compare(
        days: List<PurchaseDay>,
        closeThatDay: (ticker: String, date: LocalDate) -> Double?,
        growth: (ticker: String, date: LocalDate) -> Double?,
    ): FactorComparison {
        val missing = mutableSetOf<String>()
        fun valueOf(amounts: Map<String, Double>, date: LocalDate) = amounts.entries.sumOf { (ticker, amount) ->
            amount * (growth(ticker, date) ?: 1.0.also { missing += ticker })
        }
        val results = Strategy.entries.map { strategy ->
            val value = days.sumOf { day ->
                val money = day.spent.values.sum()
                val stocks = day.heldBefore.keys + day.shares.keys
                when (strategy) {
                    // Without prices the money counts as it was paid.
                    Strategy.ACTUAL -> valueOf(
                        day.spent.mapValues { (ticker, paid) -> closeThatDay(ticker, day.date)?.let { close -> day.shares.getValue(ticker) * close } ?: paid },
                        day.date,
                    )
                    Strategy.INDEX -> valueOf(mapOf(INDEX to money), day.date)
                    Strategy.EQUAL -> valueOf(stocks.associateWith { money / stocks.size }, day.date)
                    Strategy.PROPORTIONAL -> {
                        val worth = day.heldBefore.mapValues { (ticker, shares) -> shares * (closeThatDay(ticker, day.date) ?: 0.0.also { missing += ticker }) }
                        val total = worth.values.sum()
                        // With nothing held yet, proportional has nothing to follow: split equally.
                        valueOf(if (total > 0) worth.filterValues { it > 0 }.mapValues { it.value / total * money } else stocks.associateWith { money / stocks.size }, day.date)
                    }
                }
            }
            StrategyResult(strategy, days.sumOf { it.spent.values.sum() }, value)
        }
        return FactorComparison(results, missing)
    }

    /** The adjusted close on [date], or the last one before it; the first close when the series starts later. */
    fun <Close> closeOn(series: List<Pair<LocalDate, Close>>, date: LocalDate): Close? =
        series.lastOrNull { it.first <= date }?.second ?: series.firstOrNull()?.second
}
