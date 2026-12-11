package com.buddy.budget.portfolio.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class MissingMetricsTest {

    private val complete = StockFundamentals("GOOD3", 10.0, 0.1, 0.5, 0.1, 0.2, 0.15, 0.1, 0.5, 1e9, 2e9, 5e6)
    private val bank = StockFundamentals(
        "BANK4", 10.0, 0.1, 0.5, null, null, 0.2, 0.0, 0.0, 1e9, 2e9, 5e6,
        raw = mapOf("EV/EBIT" to "0,00", "Mrg Bruta" to "0,00%", "PSR" to "0,000", "P/Ativo" to "0,000", "ROIC" to "0,00%", "Dív.Líq/ Patrim." to "0,00"),
    )

    private fun missing(
        ticker: String,
        market: List<StockFundamentals>,
        momentum: Map<String, Double> = mapOf(ticker to 0.2),
        indexMomentum: Double? = 0.1,
        closes: Map<String, List<Pair<LocalDate, Double>>> = emptyMap(),
        errors: Map<String, String> = emptyMap(),
    ): List<MissingMetric> {
        val plan = FactorModel.plan(mapOf(ticker to 1.0), market, momentum, indexMomentum, emptyMap(), 100.0)
        return MissingMetrics.of(plan, FactorDebug(LocalDateTime.of(2026, 1, 15, 10, 30), 998, 1, 1, closes, errors))
    }

    @Test
    fun nothingIsMissingForACompleteStock() {
        assertEquals(emptyList<MissingMetric>(), missing("GOOD3.SA", listOf(complete)))
    }

    @Test
    fun namesEachMissingRatioWithWhatThePageShowed() {
        val metrics = missing("BANK4.SA", listOf(bank))
        assertEquals(listOf("EBIT/EV", "GP/A", "ROIC", "Net debt / equity"), metrics.map { it.metric })
        assertTrue(metrics.all { it.ticker == "BANK4.SA" })
        assertTrue(metrics[0].text, metrics[0].reason.contains("EV/EBIT = \"0,00\""))
        assertEquals("left out of the score", metrics[0].effect)
        assertEquals("scored as a real 0", metrics[2].effect)
    }

    @Test
    fun reportsStocksFundamentusDoesNotList() {
        val metric = missing("SOME11.SA", listOf(complete)).single()
        assertEquals("all ratios", metric.metric)
        assertTrue(metric.reason, metric.reason.contains("998"))
    }

    @Test
    fun reportsPriceErrorsAndShortHistories() {
        val failed = missing("GOOD3.SA", listOf(complete), momentum = emptyMap(), errors = mapOf("GOOD3.SA" to "HTTP 429")).single()
        assertEquals("HTTP 429", failed.reason)
        val closes = mapOf("GOOD3.SA" to List(5) { month -> LocalDate.of(2025, 8 + month, 28) to 10.0 })
        val recent = missing("GOOD3.SA", listOf(complete), momentum = emptyMap(), closes = closes).single()
        assertEquals("12-1 return", recent.metric)
        assertTrue(recent.reason, recent.reason.contains("5"))
    }

    @Test
    fun reportsAMissingIndexOnce() {
        val metric = missing("GOOD3.SA", listOf(complete), indexMomentum = null, errors = mapOf("^BVSP" to "HTTP 500")).single()
        assertEquals("^BVSP", metric.ticker)
        assertEquals("HTTP 500", metric.reason)
    }
}
