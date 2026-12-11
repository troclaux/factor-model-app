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

    // Everything closed at 10 that day, which is also what January's 9 shares cost.
    private val closes = { _: String, _: LocalDate -> 10.0 }

    private fun valueOf(comparison: FactorComparison, strategy: Strategy) = comparison.results.single { it.strategy == strategy }.value

    @Test
    fun valuesEachStrategyFromTheSameMoney() {
        val comparison = FactorBacktest.compare(listOf(january), closes) { ticker, _ -> growth[ticker] }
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
        val comparison = FactorBacktest.compare(listOf(january), closes) { ticker, _ -> growth[ticker].takeIf { ticker != "BBBB3.SA" } }
        assertEquals(setOf("BBBB3.SA"), comparison.missing)
        assertEquals(150.0, valueOf(comparison, Strategy.EQUAL), 1e-9)
    }

    @Test
    fun valuesTheSharesBoughtWhateverThePricePaid() {
        // 10 shares at 9.00 on a day that closed at 10.00: worth 100 that day, 200 after doubling, plus the 10 not spent.
        val cheaper = january.copy(shares = mapOf("AAAA3.SA" to 10))
        val comparison = FactorBacktest.compare(listOf(cheaper), closes) { ticker, _ -> growth[ticker] }
        assertEquals(210.0, valueOf(comparison, Strategy.ACTUAL), 1e-9)
        // Without prices it stays at what was paid.
        val unknown = FactorBacktest.compare(listOf(cheaper), { _, _ -> null }) { _, _ -> null }
        assertEquals(100.0, valueOf(unknown, Strategy.ACTUAL), 1e-9)
    }

    @Test
    fun completesTypedTickers() {
        assertEquals("WEGE3.SA", FactorBacktest.tickerOf(" wege3 "))
        assertEquals("WEGE3.SA", FactorBacktest.tickerOf("WEGE3.SA"))
    }

    @Test
    fun usesEachRecordsOwnDate() {
        val february = january.copy(date = "2026-02-15")
        val comparison = FactorBacktest.compare(listOf(january, february), closes) { _, date -> if (date.monthValue == 1) 2.0 else 1.0 }
        // January: 90 doubles plus 10 cash; February: flat, 90 plus 10 cash.
        assertEquals(190.0 + 100.0, valueOf(comparison, Strategy.ACTUAL), 1e-9)
        assertEquals(200.0, comparison.results.first().invested, 0.0)
    }

    @Test
    fun recordsOrdersAtThePricePaid() {
        val date = LocalDate.of(2026, 1, 15)
        val orders = listOf(PlacedOrder("AAAA3.SA", 3, 10.5), PlacedOrder("BBBB3.SA", 2, 20.0))
        val planned = FactorBacktest.recordOf(date, orders, planned = 100.0, weightsBefore = mapOf("AAAA3.SA" to 1.0))
        assertEquals("2026-01-15", planned.date)
        assertEquals(mapOf("AAAA3.SA" to 31.5, "BBBB3.SA" to 40.0), planned.spent)
        assertEquals(100.0, planned.investment, 0.0)
        // Without a plan, or when more was spent than planned, the money invested is what was spent.
        assertEquals(71.5, FactorBacktest.recordOf(date, orders, null, emptyMap()).investment, 1e-9)
        assertEquals(71.5, FactorBacktest.recordOf(date, orders, 50.0, emptyMap()).investment, 1e-9)
    }

    @Test
    fun closeOnTakesTheLastCloseAtOrBeforeTheDate() {
        val closes = listOf(LocalDate.of(2026, 1, 9) to 10.0, LocalDate.of(2026, 1, 12) to 11.0, LocalDate.of(2026, 1, 16) to 12.0)
        assertEquals(11.0, FactorBacktest.closeOn(closes, LocalDate.of(2026, 1, 15))!!, 0.0)
        assertEquals(12.0, FactorBacktest.closeOn(closes, LocalDate.of(2026, 1, 16))!!, 0.0)
        assertEquals(10.0, FactorBacktest.closeOn(closes, LocalDate.of(2026, 1, 1))!!, 0.0)
    }
}
