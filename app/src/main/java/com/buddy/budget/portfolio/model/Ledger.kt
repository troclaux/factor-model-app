package com.buddy.budget.portfolio.model

import com.buddy.budget.i18n.tr
import java.time.LocalDate

/** What changed a position; [code] is the value in carteira.db. */
enum class MovementType(val code: String, val englishLabel: String) {
    BUY("compra", "Purchase"),
    SELL("venda", "Sale"),
    BONUS("bonificacao", "Bonus shares"),
    SPLIT("desdobro", "Split"),
    REVERSE_SPLIT("grupamento", "Reverse split"),
    FRACTION_OUT("fracao_saida", "Fraction removed");

    /** The label in the app's language. */
    val label: String get() = tr(englishLabel)
}

/** One change of a position, with the position after it, as carteira.db calculated it. Nothing is recalculated here. */
data class Movement(
    val ticker: String,
    val company: String?,
    /** When the order was traded, or the date of the event. */
    val date: LocalDate,
    val type: MovementType,
    /** Negative when shares leave. */
    val quantity: Double,
    /** Price traded, its total without fees and what it cost with fees; null for events. */
    val price: Double?,
    val total: Double?,
    val cost: Double?,
    val sharesAfter: Double,
    val costAfter: Double,
    /** Null once nothing is held. */
    val averageAfter: Double?,
    /** Gain or loss of a sale. */
    val result: Double?,
    /** Whether a brokerage note proves the order; null for events. */
    val proven: Boolean?,
    /** The ratio of a split, as described in the database. */
    val factor: String?,
    /** Cost per share the company assigned to bonus shares. */
    val bonusCost: Double?,
)

/** Everything read from carteira.db. [movements] are in the order the database applied them. */
data class Ledger(
    val movements: List<Movement>,
    /** When the database was generated. */
    val updatedOn: LocalDate?,
    val lastOrderOn: LocalDate?,
) {
    /** Each stock's last movement, which holds its position: stocks held first, then the ones sold, by ticker. */
    val positions: List<Movement> = movements.groupBy { it.ticker }.map { (_, ofTicker) -> ofTicker.last() }
        .sortedWith(compareBy({ it.sharesAfter <= 0 }, { it.ticker }))
}
