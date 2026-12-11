package com.buddy.budget.portfolio.model

import com.buddy.budget.i18n.tr
import java.time.LocalDate

/** One month's factor buys that you confirmed you placed, kept to compare later against simple alternatives. */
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
) {
    val totalSpent: Double get() = spent.values.sum()
}

/** One buy as it was filled. */
data class PlacedOrder(val ticker: String, val shares: Int, val price: Double)

/** What the same monthly money would be worth today under each way of investing it. */
enum class Strategy(val englishLabel: String) {
    ACTUAL("Your factor buys"),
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

    /** A typed B3 code as Yahoo names it: "wege3" → "WEGE3.SA". */
    fun tickerOf(text: String): String = text.trim().uppercase().let { if (it.isEmpty() || "." in it) it else "$it.SA" }

    /** The record of [orders]. Money planned for the month but not spent stays as cash; without a plan, only what was spent counts. */
    fun recordOf(date: LocalDate, orders: List<PlacedOrder>, planned: Double?, weightsBefore: Map<String, Double>): FactorRecord {
        val spent = orders.associate { it.ticker to it.shares * it.price }
        return FactorRecord(
            date = date.toString(),
            investment = maxOf(planned ?: 0.0, spent.values.sum()),
            shares = orders.associate { it.ticker to it.shares },
            spent = spent,
            weightsBefore = weightsBefore,
        )
    }

    /**
     * Values every record's money today under each strategy. [growth] is the adjusted close today divided by the
     * adjusted close on the record's date (so dividends count), or null when unknown. [closeThatDay] is the price the
     * stock closed at on that date. Your actual buys are the shares you bought, so paying less than the close is a gain
     * from day one, and the money they didn't spend stays as cash; the alternatives invest all of it at the close, in
     * fractions of shares.
     */
    fun compare(
        records: List<FactorRecord>,
        closeThatDay: (ticker: String, date: LocalDate) -> Double?,
        growth: (ticker: String, date: LocalDate) -> Double?,
    ): FactorComparison {
        val missing = mutableSetOf<String>()
        fun valueOf(amounts: Map<String, Double>, date: LocalDate) = amounts.entries.sumOf { (ticker, amount) ->
            amount * (growth(ticker, date) ?: 1.0.also { missing += ticker })
        }
        val results = Strategy.entries.map { strategy ->
            val value = records.sumOf { record ->
                val date = LocalDate.parse(record.date)
                val cash = record.investment - record.totalSpent
                when (strategy) {
                    Strategy.ACTUAL -> {
                        // Without prices the money counts as it was paid.
                        val worthThatDay = record.spent.mapValues { (ticker, paid) ->
                            closeThatDay(ticker, date)?.let { close -> record.shares.getValue(ticker) * close } ?: paid
                        }
                        valueOf(worthThatDay, date) + cash
                    }
                    Strategy.INDEX -> valueOf(mapOf(INDEX to record.investment), date)
                    Strategy.EQUAL -> valueOf(record.weightsBefore.keys.associateWith { record.investment / record.weightsBefore.size }, date)
                    Strategy.PROPORTIONAL -> {
                        val total = record.weightsBefore.values.sum()
                        // With nothing held yet, proportional has nothing to follow: split equally.
                        val weights = if (total > 0) record.weightsBefore.mapValues { it.value / total } else record.weightsBefore.mapValues { 1.0 / record.weightsBefore.size }
                        valueOf(weights.mapValues { it.value * record.investment }, date)
                    }
                }
            }
            StrategyResult(strategy, records.sumOf { it.investment }, value)
        }
        return FactorComparison(results, missing)
    }

    /** The adjusted close on [date], or the last one before it; the first close when the series starts later. */
    fun <Close> closeOn(series: List<Pair<LocalDate, Close>>, date: LocalDate): Close? =
        series.lastOrNull { it.first <= date }?.second ?: series.firstOrNull()?.second
}
