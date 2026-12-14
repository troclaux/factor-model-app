package com.buddy.budget.portfolio.model

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class FactorBacktestTest {

    private val january = PurchaseDay(
        date = LocalDate.of(2026, 1, 15),
        shares = mapOf("AAAA3.SA" to 10.0),
        spent = mapOf("AAAA3.SA" to 100.0),
        heldBefore = mapOf("AAAA3.SA" to 1.0, "BBBB3.SA" to 3.0),
    )

    // Since January AAAA3 doubled, BBBB3 is flat and the index rose 10%.
    private val growth = mapOf("AAAA3.SA" to 2.0, "BBBB3.SA" to 1.0, FactorBacktest.INDEX to 1.1)

    // Everything closed at 10 that day, which is also what January's shares cost.
    private val closes = { _: String, _: LocalDate -> 10.0 }

    private fun valueOf(comparison: FactorComparison, strategy: Strategy) = comparison.results.single { it.strategy == strategy }.value

    @Test
    fun valuesEachStrategyFromTheSameMoney() {
        val comparison = FactorBacktest.compare(listOf(january), closes) { ticker, _ -> growth[ticker] }
        assertEquals(200.0, valueOf(comparison, Strategy.ACTUAL), 1e-9)
        assertEquals(110.0, valueOf(comparison, Strategy.INDEX), 1e-9)
        assertEquals(150.0, valueOf(comparison, Strategy.EQUAL), 1e-9)
        assertEquals(125.0, valueOf(comparison, Strategy.PROPORTIONAL), 1e-9)
        comparison.results.forEach { assertEquals(100.0, it.invested, 0.0) }
        assertEquals(1.0, comparison.results.single { it.strategy == Strategy.ACTUAL }.gain, 1e-9)
    }

    @Test
    fun tickersWithoutPricesCountAsPaid() {
        val comparison = FactorBacktest.compare(listOf(january), closes) { ticker, _ -> growth[ticker].takeIf { ticker != "BBBB3.SA" } }
        assertEquals(setOf("BBBB3.SA"), comparison.missing)
        assertEquals(150.0, valueOf(comparison, Strategy.EQUAL), 1e-9)
    }

    @Test
    fun valuesTheSharesBoughtWhateverThePricePaid() {
        // 10 shares at 9.00 on a day that closed at 10.00: worth 100 that day, 200 after doubling.
        val cheaper = january.copy(spent = mapOf("AAAA3.SA" to 90.0))
        val comparison = FactorBacktest.compare(listOf(cheaper), closes) { ticker, _ -> growth[ticker] }
        assertEquals(200.0, valueOf(comparison, Strategy.ACTUAL), 1e-9)
        // Without prices it stays at what was paid, under every strategy.
        val unknown = FactorBacktest.compare(listOf(cheaper), { _, _ -> null }) { _, _ -> null }
        unknown.results.forEach { assertEquals(90.0, it.value, 1e-9) }
    }

    @Test
    fun splitsTheFirstPurchaseAmongTheStocksBought() {
        val first = january.copy(heldBefore = emptyMap())
        val comparison = FactorBacktest.compare(listOf(first), closes) { ticker, _ -> growth[ticker] }
        assertEquals(200.0, valueOf(comparison, Strategy.EQUAL), 1e-9)
        assertEquals(200.0, valueOf(comparison, Strategy.PROPORTIONAL), 1e-9)
    }

    @Test
    fun usesEachPurchasesOwnDate() {
        val february = january.copy(date = LocalDate.of(2026, 2, 15))
        val comparison = FactorBacktest.compare(listOf(january, february), closes) { _, date -> if (date.monthValue == 1) 2.0 else 1.0 }
        assertEquals(200.0 + 100.0, valueOf(comparison, Strategy.ACTUAL), 1e-9)
        assertEquals(200.0, comparison.results.first().invested, 0.0)
    }

    private fun movement(ticker: String, date: String, type: MovementType, quantity: Double, cost: Double?, sharesAfter: Double) = Movement(
        ticker, null, LocalDate.parse(date), type, quantity, null, null, cost, sharesAfter, 0.0, null, null, null, null, null,
    )

    @Test
    fun groupsPurchasesByDayWithWhatWasHeldBefore() {
        val movements = listOf(
            movement("AAAA3", "2025-12-01", MovementType.BUY, 5.0, 50.0, 5.0),
            movement("CCCC3", "2025-12-01", MovementType.BUY, 1.0, 10.0, 1.0),
            movement("AAAA3", "2025-12-20", MovementType.SPLIT, 5.0, null, 10.0),
            movement("CCCC3", "2025-12-21", MovementType.SELL, -1.0, 9.0, 0.0),
            movement("AAAA3", "2026-01-15", MovementType.BUY, 2.0, 12.0, 12.0),
            movement("BBBB3", "2026-01-15", MovementType.BUY, 3.0, 30.0, 3.0),
            movement("BBBB3", "2026-01-15", MovementType.BUY, 1.0, 11.0, 4.0),
        )
        val day = FactorBacktest.purchaseDays(movements, LocalDate.of(2026, 1, 1)).single()
        assertEquals(mapOf("AAAA3.SA" to 2.0, "BBBB3.SA" to 4.0), day.shares)
        assertEquals(mapOf("AAAA3.SA" to 12.0, "BBBB3.SA" to 41.0), day.spent)
        assertEquals(mapOf("AAAA3.SA" to 10.0), day.heldBefore)
        assertEquals(2, FactorBacktest.purchaseDays(movements, LocalDate.of(2025, 1, 1)).size)
    }

    @Test
    fun closeOnTakesTheLastCloseAtOrBeforeTheDate() {
        val closes = listOf(LocalDate.of(2026, 1, 9) to 10.0, LocalDate.of(2026, 1, 12) to 11.0, LocalDate.of(2026, 1, 16) to 12.0)
        assertEquals(11.0, FactorBacktest.closeOn(closes, LocalDate.of(2026, 1, 15))!!, 0.0)
        assertEquals(12.0, FactorBacktest.closeOn(closes, LocalDate.of(2026, 1, 16))!!, 0.0)
        assertEquals(10.0, FactorBacktest.closeOn(closes, LocalDate.of(2026, 1, 1))!!, 0.0)
    }
}
