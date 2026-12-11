package com.buddy.budget.portfolio.model

import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class FactorReportTest {

    private val market = listOf(
        StockFundamentals("GOOD3", 10.0, 0.1, 0.5, 0.1, 0.2, 0.15, 0.1, 0.5, 1e9, 2e9, 5e6),
        StockFundamentals("LOSS3", 10.0, -0.05, 0.5, 0.1, 0.2, -0.1, 0.1, 0.5, 1e9, 2e9, 5e6),
    )
    private val plan = FactorModel.plan(
        mapOf("GOOD3.SA" to 2.0, "LOSS3.SA" to 1.0), market,
        mapOf("GOOD3.SA" to 0.3), 0.1, latestPrices = emptyMap(), investment = 100.0,
    )
    private val calculatedAt = LocalDateTime.of(2026, 1, 15, 10, 30)
    private val debug = FactorDebug(
        calculatedAt, 998, 1200, 800,
        mapOf("GOOD3.SA" to listOf(LocalDate.of(2025, 12, 31) to 9.5, LocalDate.of(2026, 1, 15) to 10.0)),
        mapOf("LOSS3.SA" to "HTTP 404"),
    )

    @Test
    fun textListsOrdersScoresRatiosAndNotes() {
        val text = FactorReport.text(plan, debug)
        // 100 buys 10 shares of the only stock that may get money.
        assertTrue(text, Regex("GOOD3\\.SA\\s+10\\s+10\\.00\\s+100\\.00").containsMatchIn(text))
        assertTrue(text, text.contains("2026-01-15 10:30"))
        assertTrue(text, text.contains("E/P") && text.contains("30.0%"))
        assertTrue(text, text.contains("LOSS3.SA:"))
    }

    @Test
    fun textStandsOnItsOwn() {
        val text = FactorReport.text(plan, debug)
        assertTrue(text, text.contains("- LOSS3.SA · latest price and 12-1 return · Yahoo Finance: HTTP 404"))
        assertTrue(text, text.contains("https://www.fundamentus.com.br/detalhes.php?papel=GOOD3"))
        assertTrue(text, Glossary.factors.all { text.contains(it.explanation) })
        assertTrue(text, text.contains("2025-12-31  9.5000"))
    }

    @Test
    fun debugListsClosesTimingsAndPriceErrors() {
        val text = FactorReport.debug(plan, debug)
        assertTrue(text, text.contains("998") && text.contains("1200 ms"))
        assertTrue(text, text.contains("2025-12-31  9.5000"))
        assertTrue(text, text.contains("LOSS3.SA") && text.contains("HTTP 404"))
    }
}
