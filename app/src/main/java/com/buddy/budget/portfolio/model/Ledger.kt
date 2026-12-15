package com.buddy.budget.portfolio.model

import com.buddy.budget.i18n.tr
import java.time.LocalDate

/** What changed a position; [code] is the value of tipo_mov in carteira.db. */
enum class MovementType(val code: String, val englishLabel: String) {
    BUY("compra", "Purchase"),
    SELL("venda", "Sale"),
    BONUS("bonificacao", "Bonus shares"),
    SPLIT("desdobro", "Split"),
    REVERSE_SPLIT("grupamento", "Reverse split"),
    FRACTION_OUT("fracao", "Fraction removed");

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
    /** Price traded, its total without fees and what it cost with fees (a sale: what it brought in); null for events. */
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
    /** The order's share of its note's fees; null for events. */
    val fees: Double? = null,
    /** Cost taken out by a sale or a fraction removed, at the average price. */
    val costRemoved: Double? = null,
    /** A warning the database left on this step, such as a sale larger than what was held. */
    val note: String? = null,
    /** The company's notice of an event. */
    val document: String? = null,
    /** Where the brokerage note of an order can be opened. */
    val noteLink: String? = null,
)

/** A stock as held now, or with nothing held; [orders] of them proven by a brokerage note. */
data class Position(
    val ticker: String,
    val company: String?,
    val shares: Double,
    val cost: Double,
    val average: Double?,
    val orders: Int,
    val proven: Int,
)

/** Cash received for a fraction sold at auction, and its gain or loss against the cost of the fraction. */
data class FractionAuction(val ticker: String, val date: LocalDate, val quantity: Double, val received: Double, val costRemoved: Double?, val result: Double?)

/** A stock's position on 31/12 of [year], at cost (Bens e Direitos), or on [until] while the year isn't over. */
data class YearPosition(
    val ticker: String,
    val company: String?,
    val year: Int,
    val until: LocalDate,
    val partial: Boolean,
    val shares: Double,
    val cost: Double,
    val average: Double?,
)

/** A stock's payments in one year. A null amount means none was reported, which is not zero. */
data class DividendYear(
    val ticker: String,
    val year: Int,
    val dividends: Double?,
    val jcpGross: Double?,
    val jcpWithheld: Double?,
    val jcpNet: Double?,
    val income: Double?,
    val other: Double?,
    val total: Double?,
    val count: Int,
)

/** One month of the stock sales report, for reference only: the app neither issues nor pays a DARF. */
data class MonthReport(
    /** AAAA-MM. */
    val month: String,
    val sales: Double,
    val gain: Double,
    val exempt: Boolean,
    val dayTrade: Boolean,
    val darfDue: Boolean,
    val darfCode: String?,
    val darfDueOn: LocalDate?,
    val note: String?,
)

/** A stock whose calculated quantity differs from what B3 reported at the end of a month. */
data class PositionCheck(val reference: LocalDate, val ticker: String, val calculated: Double, val b3: Double, val difference: Double, val source: String)

/** The dividends of a month in the database against B3's report; [reported] and [difference] are null without a report. */
data class DividendCheck(val month: String, val inDatabase: Double, val reported: Double?, val difference: Double?, val source: String?)

/** Everything read from carteira.db. [movements] are in the order they happened. */
data class Ledger(
    val movements: List<Movement>,
    /** Stocks held, by ticker, then the ones sold. */
    val positions: List<Position>,
    /** When the database was generated, and its last order. */
    val updatedOn: LocalDate?,
    val lastOrderOn: LocalDate?,
    val version: Int,
    val auctions: List<FractionAuction> = emptyList(),
    val yearPositions: List<YearPosition> = emptyList(),
    val dividendYears: List<DividendYear> = emptyList(),
    val months: List<MonthReport> = emptyList(),
    val positionChecks: List<PositionCheck> = emptyList(),
    val dividendChecks: List<DividendCheck> = emptyList(),
)
