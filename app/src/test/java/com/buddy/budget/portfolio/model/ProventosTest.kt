package com.buddy.budget.portfolio.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime

class ProventosTest {

    private val now = LocalDateTime.of(2026, 12, 29, 9, 0)
    private val first = Provento(
        "BRPETRACNPR6", "JRS CAP PROPRIO", BigDecimal("0.35"), LocalDate.of(2026, 12, 2), LocalDate.of(2026, 12, 21), LocalDate.of(2027, 2, 22),
    )
    private val petr4 = listOf("PETR4.SA")

    private fun ProventoLog.check(vararg proventos: Provento, tickers: List<String> = petr4) = after(mapOf("PETR" to Result.success(proventos.toList())), tickers, now)

    @Test
    fun theFirstCheckOnlyRemembers() {
        val log = ProventoLog().check(first)
        assertEquals(emptyList<ProventoWarning>(), log.warnings)
        assertEquals(emptyList<ProventoWarning>(), log.check(first).warnings)
    }

    @Test
    fun warnsOnceOfANewProventoUntilSeen() {
        val new = first.copy(type = "DIVIDENDO")
        val log = ProventoLog().check(first).check(first, new)
        assertEquals(listOf(ProventoWarning("PETR4", new)), log.warnings)
        assertEquals(log.warnings, log.check(first, new).warnings)
        assertEquals(emptyList<ProventoWarning>(), log.copy(warnings = emptyList()).check(first, new).warnings)
    }

    @Test
    fun warnsOfTheFirstProventoOfACompanyThatHadNone() {
        assertEquals(listOf(ProventoWarning("PETR4", first)), ProventoLog().check().check(first).warnings)
    }

    @Test
    fun aPaymentDateAddedIsAChange() {
        val undated = first.copy(paidOn = null)
        assertEquals(listOf(ProventoWarning("PETR4", first, undated)), ProventoLog().check(undated).check(first).warnings)
    }

    @Test
    fun matchesEachChangeWithItsOwnInstallment() {
        val small = first.copy(grossAmount = BigDecimal("0.10"), paidOn = null)
        val large = first.copy(paidOn = null)
        val corrected = small.copy(grossAmount = BigDecimal("0.11"))
        val log = ProventoLog().check(small, large).check(corrected, first)
        assertEquals(listOf(ProventoWarning("PETR4", corrected, small), ProventoWarning("PETR4", first, large)), log.warnings)
    }

    @Test
    fun equalInstallmentsAreNotMerged() {
        assertEquals(listOf(ProventoWarning("PETR4", first)), ProventoLog().check(first).check(first, first).warnings)
    }

    @Test
    fun aMonthlyProventoReplacingTheOldestIsNew() {
        // Itaú approves a year of equal monthly JCP on one day; each month one leaves B3's list as another enters it.
        val nextMonth = first.copy(lastDayWithRight = LocalDate.of(2027, 1, 29), paidOn = LocalDate.of(2027, 3, 1))
        assertEquals(listOf(ProventoWarning("PETR4", nextMonth)), ProventoLog().check(first).check(nextMonth).warnings)
    }

    @Test
    fun warnsOnlyOfTheShareClassesHeld() {
        val common = first.copy(isin = "BRPETRACNOR9")
        val receipt = first.copy(isin = "BRPETRA04PR8")
        val start = ProventoLog().check()
        assertEquals(listOf(ProventoWarning("PETR4", first)), start.check(first, common, receipt).warnings)
        assertEquals(
            listOf(ProventoWarning("PETR3", common), ProventoWarning("PETR4", first)),
            start.check(first, common, receipt, tickers = listOf("PETR3.SA", "PETR4.SA")).warnings,
        )
        fun paid(ticker: String, isin: String) = B3Ticker.parse(ticker)!!.isPaid(first.copy(isin = isin))
        assertTrue(paid("TAEE11.SA", "BRTAEECDAM10") && paid("BPAC11.SA", "BRBPACUNT006") && paid("HGLG11.SA", "BRHGLGCTF004"))
        assertTrue(paid("AURA33.SA", "BRAURABDR001") && paid("B3SA3.SA", "BRB3SAACNOR6") && paid("USIM5.SA", "BRUSIMACNPA6"))
        listOf("AAPL", "PETR4", "PETR12.SA", "^BVSP").forEach { assertNull(it, B3Ticker.parse(it)) }
    }

    @Test
    fun aFailureKeepsWhatWasListed() {
        val log = ProventoLog().check(first)
        val failed = log.after(mapOf("PETR" to Result.failure(IllegalStateException("B3: HTTP 500"))), petr4, now.plusHours(7))
        assertEquals(mapOf("PETR" to "B3: HTTP 500"), failed.errors)
        assertEquals(log.listed, failed.listed)
        assertTrue(failed.isDue(petr4, now.plusHours(7)))
        assertEquals(emptyList<ProventoWarning>(), failed.check(first).warnings)
    }

    @Test
    fun aListSuddenlyEmptyIsAnError() {
        val log = ProventoLog().check(first).check()
        assertEquals(setOf("PETR"), log.errors.keys)
        assertEquals(listOf(first), log.listed["PETR"])
        val old = first.copy(lastDayWithRight = LocalDate.of(2025, 12, 28))
        assertEquals(emptyMap<String, String>(), ProventoLog().check(old).check().errors)
    }

    @Test
    fun checksAgainAfterHoursOrWithANewStock() {
        val log = ProventoLog().check(first)
        assertTrue(ProventoLog().isDue(petr4, now))
        assertFalse(ProventoLog().isDue(listOf("AAPL"), now))
        assertFalse(log.isDue(petr4, now.plusHours(5)))
        assertTrue(log.isDue(petr4, now.plusHours(6)))
        assertTrue(log.isDue(petr4 + "VALE3.SA", now))
    }

    @Test
    fun theExDateIsTheNextTradingDay() {
        fun ex(date: String) = first.copy(lastDayWithRight = LocalDate.parse(date)).exDate.toString()
        assertEquals("2026-03-16", ex("2026-03-13")) // Weekend.
        assertEquals("2026-02-18", ex("2026-02-13")) // Carnival.
        assertEquals("2026-04-06", ex("2026-04-02")) // Good Friday.
        assertEquals("2026-06-05", ex("2026-06-03")) // Corpus Christi.
        assertEquals("2026-12-28", ex("2026-12-23")) // Christmas Eve and Christmas.
        assertEquals("2027-01-04", ex("2026-12-30")) // Year end.
        assertEquals("2027-03-29", ex("2027-03-25")) // Good Friday.
        assertNull(first.copy(lastDayWithRight = null).exDate)
    }
}
