package com.buddy.budget.portfolio.model

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class FactorBacktestTest {

    private val january = FactorRecord(
        date = "2026-01-15",
        investment = 100.0,
        shares = mapOf("AAAA3.SA" to 9),
        spent = mapOf("AAAA3.SA" to 90.0),
        weightsBefore = mapOf("AAAA3.SA" to 0.25, "BBBB3.SA" to 0.75),
    )

    // Since January AAAA3 doubled, BBBB3 is flat and the index rose 10%.
    private val growth = mapOf("AAAA3.SA" to 2.0, "BBBB3.SA" to 1.0, FactorBacktest.INDEX to 1.1)

    private fun valueOf(comparison: FactorComparison, strategy: Strategy) = comparison.results.single { it.strategy == strategy }.value

    @Test
    fun valuesEachStrategyFromTheSameMoney() {
        val comparison = FactorBacktest.compare(listOf(january)) { ticker, _ -> growth[ticker] }
        // 90 in AAAA3 doubles; the 10 not spent stays cash.
        assertEquals(190.0, valueOf(comparison, Strategy.ACTUAL), 1e-9)
        assertEquals(110.0, valueOf(comparison, Strategy.INDEX), 1e-9)
        assertEquals(150.0, valueOf(comparison, Strategy.EQUAL), 1e-9)
        assertEquals(125.0, valueOf(comparison, Strategy.PROPORTIONAL), 1e-9)
        comparison.results.forEach { assertEquals(100.0, it.invested, 0.0) }
        assertEquals(0.9, comparison.results.single { it.strategy == Strategy.ACTUAL }.gain, 1e-9)
    }

    @Test
    fun tickersWithoutPricesCountAsCash() {
        val comparison = FactorBacktest.compare(listOf(january)) { ticker, _ -> growth[ticker].takeIf { ticker != "BBBB3.SA" } }
        assertEquals(setOf("BBBB3.SA"), comparison.missing)
        assertEquals(150.0, valueOf(comparison, Strategy.EQUAL), 1e-9)
    }

    @Test
    fun usesEachRecordsOwnDate() {
        val february = january.copy(date = "2026-02-15")
        val comparison = FactorBacktest.compare(listOf(january, february)) { _, date -> if (date.monthValue == 1) 2.0 else 1.0 }
        // January: 90 doubles plus 10 cash; February: flat, 90 plus 10 cash.
        assertEquals(190.0 + 100.0, valueOf(comparison, Strategy.ACTUAL), 1e-9)
        assertEquals(200.0, comparison.results.first().invested, 0.0)
    }

    @Test
    fun closeOnTakesTheLastCloseAtOrBeforeTheDate() {
        val closes = listOf(LocalDate.of(2026, 1, 9) to 10.0, LocalDate.of(2026, 1, 12) to 11.0, LocalDate.of(2026, 1, 16) to 12.0)
        assertEquals(11.0, FactorBacktest.closeOn(closes, LocalDate.of(2026, 1, 15))!!, 0.0)
        assertEquals(12.0, FactorBacktest.closeOn(closes, LocalDate.of(2026, 1, 16))!!, 0.0)
        assertEquals(10.0, FactorBacktest.closeOn(closes, LocalDate.of(2026, 1, 1))!!, 0.0)
    }
}
