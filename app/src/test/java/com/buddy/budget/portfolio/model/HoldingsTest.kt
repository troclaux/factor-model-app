package com.buddy.budget.portfolio.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HoldingsTest {

    @Test
    fun valuesEachStockLargestFirst() {
        val holdings = valueHoldings(mapOf("AAAA3.SA" to 10.0, "BBBB3.SA" to 5.0), mapOf("AAAA3.SA" to 10.0, "BBBB3.SA" to 60.0))
        assertEquals(listOf("BBBB3.SA", "AAAA3.SA"), holdings.map { it.ticker })
        assertEquals(listOf(300.0, 100.0), holdings.map { it.value })
        assertEquals(listOf(0.75, 0.25), holdings.map { it.weight })
    }

    @Test
    fun leavesStocksWithoutAPriceOutOfTheWeights() {
        val holding = valueHoldings(mapOf("AAAA3.SA" to 10.0, "BBBB3.SA" to 5.0), mapOf("AAAA3.SA" to 10.0)).single()
        assertEquals("AAAA3.SA", holding.ticker)
        assertEquals(1.0, holding.weight, 1e-9)
        assertTrue(valueHoldings(mapOf("AAAA3.SA" to 10.0), emptyMap()).isEmpty())
    }
}
