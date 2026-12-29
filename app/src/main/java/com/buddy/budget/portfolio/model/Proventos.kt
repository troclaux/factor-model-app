package com.buddy.budget.portfolio.model

import com.buddy.budget.i18n.tr
import java.math.BigDecimal
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime

/** A cash distribution of one share class, as B3 lists it. A date B3 has not set is null. */
data class Provento(
    /** Identifies the share class: ON, PN and units may be paid different amounts. */
    val isin: String,
    /** As B3 names it, e.g. DIVIDENDO or JRS CAP PROPRIO. */
    val type: String,
    /** Per share, before the income tax withheld from JCP. */
    val grossAmount: BigDecimal,
    val approvedOn: LocalDate?,
    /** Data com: the last day to buy the share with the right to be paid. */
    val lastDayWithRight: LocalDate?,
    val paidOn: LocalDate?,
) {
    /** The first trading day without the right. */
    val exDate: LocalDate? get() = lastDayWithRight?.let(B3Calendar::tradingDayAfter)

    /** The type in the app's language; one the app doesn't know stays as B3 names it. */
    val typeLabel: String
        get() = when (type) {
            "DIVIDENDO" -> tr("Dividend")
            "JRS CAP PROPRIO" -> tr("JCP")
            "RENDIMENTO" -> tr("Income distribution")
            else -> type
        }
}

/** A provento of a held [ticker] not seen before, or one that changed since: [previous] is what B3 listed then. */
data class ProventoWarning(val ticker: String, val provento: Provento, val previous: Provento? = null)

/** What the checks found so far. [listed] and [errors] are by issuer code (PETR). */
data class ProventoLog(
    val checkedAt: LocalDateTime? = null,
    val listed: Map<String, List<Provento>> = emptyMap(),
    /** Not yet marked as seen. */
    val warnings: List<ProventoWarning> = emptyList(),
    val errors: Map<String, String> = emptyMap(),
) {
    /** Whether [tickers] should be checked again: hours have passed, or some issuer was never checked. */
    fun isDue(tickers: Collection<String>, now: LocalDateTime): Boolean {
        val issuers = tickers.mapNotNull { B3Ticker.parse(it)?.issuer }
        return issuers.isNotEmpty() &&
            (checkedAt == null || checkedAt.plusHours(HOURS_BETWEEN_CHECKS) <= now || issuers.any { it !in listed && it !in errors })
    }

    /**
     * Adds a check of the issuers of the held [tickers]. An issuer's first list is only remembered, so what it had
     * already announced raises no warning. If nothing could be checked, the next check stays due.
     */
    fun after(check: Map<String, Result<List<Provento>>>, tickers: Collection<String>, now: LocalDateTime): ProventoLog {
        val outcomes = check.mapValues { (issuer, outcome) -> outcome.mapCatching { it.also { current -> requireNotEmptied(listed[issuer], current, now.toLocalDate()) } } }
        val lists = outcomes.mapNotNull { (issuer, outcome) -> outcome.getOrNull()?.let { issuer to it } }.toMap()
        val found = tickers.mapNotNull(B3Ticker::parse).flatMap { ticker ->
            val before = listed[ticker.issuer] ?: return@flatMap emptyList()
            changes(before.filter(ticker::isPaid), lists[ticker.issuer].orEmpty().filter(ticker::isPaid))
                .map { (provento, previous) -> ProventoWarning(ticker.code, provento, previous) }
        }
        return ProventoLog(
            checkedAt = if (lists.isEmpty()) checkedAt else now,
            listed = listed + lists,
            warnings = found + warnings,
            errors = outcomes.mapNotNull { (issuer, outcome) -> outcome.exceptionOrNull()?.let { issuer to (it.message ?: it.javaClass.simpleName) } }.toMap(),
        )
    }

    private companion object {
        /** Twice a day or so. */
        const val HOURS_BETWEEN_CHECKS = 6L

        /** B3 lists the last 12 months, so a list can't lose recent proventos all at once. */
        fun requireNotEmptied(before: List<Provento>?, current: List<Provento>, today: LocalDate) {
            val recent = before.orEmpty().any { it.lastDayWithRight?.isAfter(today.minusMonths(10)) == true }
            check(current.isNotEmpty() || !recent) { "B3: " + tr("the proventos it listed before are gone from its answer") }
        }

        /**
         * What is in [current] and not in [before], each with what it replaces, if anything. Proventos equal in everything
         * are told apart only by how many there are. One that replaces another has the same type, approval and data com;
         * those that merely left the list, being over a year old, are not reported.
         */
        fun changes(before: List<Provento>, current: List<Provento>): List<Pair<Provento, Provento?>> {
            val gone = before.toMutableList()
            val added = current.filterNot { gone.remove(it) }
            // The ones that only got another payment date first, so they aren't taken for a change of another's amount.
            val previous = arrayOfNulls<Provento>(added.size)
            for (sameAmount in listOf(true, false)) {
                added.forEachIndexed { index, provento ->
                    if (previous[index] != null) return@forEachIndexed
                    previous[index] = gone.firstOrNull {
                        it.type == provento.type && it.isin == provento.isin && it.approvedOn == provento.approvedOn &&
                            it.lastDayWithRight == provento.lastDayWithRight && (!sameAmount || it.grossAmount == provento.grossAmount)
                    }?.also { gone.remove(it) }
                }
            }
            return added.zip(previous)
        }
    }
}

/** A B3 ticker split into its issuer (PETR) and the kinds of ISIN its number stands for. */
class B3Ticker private constructor(val code: String, val issuer: String, private val isinKinds: List<String>) {

    /** Whether [provento] is paid to this ticker's share class. An ISIN is BR, the issuer, the kind and a check digit. */
    fun isPaid(provento: Provento) = isinKinds.any { provento.isin.startsWith("BR$issuer$it") }

    companion object {
        private val pattern = Regex("""([A-Z][A-Z0-9]{3})(\d{1,2})\.SA""")
        private val bdr = listOf("BDR")
        private val isinKinds = mapOf(
            "3" to listOf("ACNOR"),
            "4" to listOf("ACNPR"),
            "5" to listOf("ACNPA"),
            "6" to listOf("ACNPB"),
            "7" to listOf("ACNPC"),
            "8" to listOf("ACNPD"),
            // Units and funds.
            "11" to listOf("CDA", "UNT", "CTF"),
            "31" to bdr, "32" to bdr, "33" to bdr, "34" to bdr, "35" to bdr, "39" to bdr,
        )

        /** Null when [ticker], as typed in My portfolio, is not a B3 share, unit, fund or BDR. */
        fun parse(ticker: String): B3Ticker? {
            val (issuer, number) = pattern.matchEntire(ticker)?.destructured ?: return null
            return isinKinds[number]?.let { B3Ticker(issuer + number, issuer, it) }
        }
    }
}

/** The days B3 trades shares, by the holidays in force since 2024. */
object B3Calendar {

    fun tradingDayAfter(date: LocalDate): LocalDate = generateSequence(date.plusDays(1)) { it.plusDays(1) }.first(::isTradingDay)

    private fun isTradingDay(date: LocalDate): Boolean {
        val easter = easter(date.year)
        return date.dayOfWeek !in listOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY) &&
            (date.monthValue to date.dayOfMonth) !in fixedHolidays &&
            // Carnival's Monday and Tuesday, Good Friday and Corpus Christi.
            date !in listOf(easter.minusDays(48), easter.minusDays(47), easter.minusDays(2), easter.plusDays(60))
    }

    private val fixedHolidays = setOf(
        1 to 1, 4 to 21, 5 to 1, 9 to 7, 10 to 12, 11 to 2, 11 to 15, 11 to 20, 12 to 25,
        // Not holidays, but B3 doesn't open.
        12 to 24, 12 to 31,
    )

    /** Gauss' method, valid from 1900 to 2099. */
    private fun easter(year: Int): LocalDate {
        val moon = (19 * (year % 19) + 24) % 30
        val weekday = (2 * (year % 4) + 4 * (year % 7) + 6 * moon + 5) % 7
        val days = moon + weekday
        val late = days == 35 || (days == 34 && moon == 28 && year % 19 > 10)
        return LocalDate.of(year, 3, 22).plusDays((if (late) days - 7 else days).toLong())
    }
}
