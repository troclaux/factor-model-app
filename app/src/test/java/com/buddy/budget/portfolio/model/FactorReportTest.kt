package com.buddy.budget.portfolio.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun researchListsOrdersScoresRatiosAndNotes() {
        val text = FactorReport.research(plan, debug)
        // All the money goes to the only stock that may get it.
        assertTrue(text, Regex("GOOD3\\.SA\\s+10\\.00\\s+100\\.0%").containsMatchIn(text))
        assertTrue(text, text.contains("2026-01-15 10:30"))
        assertTrue(text, text.contains("E/P") && text.contains("30.0%"))
        assertTrue(text, text.contains("LOSS3.SA:"))
    }

    @Test
    fun researchStandsOnItsOwn() {
        val text = FactorReport.research(plan, debug)
        assertTrue(text, text.contains("- LOSS3.SA · latest price and 12-1 return · Yahoo Finance: HTTP 404"))
        assertTrue(text, text.contains("https://www.fundamentus.com.br/detalhes.php?papel=GOOD3"))
        assertTrue(text, Glossary.factors.all { text.contains(it.explanation) })
    }

    @Test
    fun insightsExplainEveryStockAndMatchTheResearchReport() {
        val text = FactorReport.insights(plan, debug)
        assertTrue(text, text.contains("2026-01-15"))
        plan.stocks.forEach { stock ->
            assertTrue(text, text.contains("${stock.ticker} · Score"))
            FactorReport.why(plan, stock).forEach { assertTrue(text, text.contains("- $it")) }
        }
        assertTrue(text, text.contains("Market median"))
        // The same explanations as the full report, below the introduction.
        assertTrue(FactorReport.research(plan, debug).contains(text.substringAfter("\n\n").trim()))
    }

    @Test
    fun insightsOfOneStockLeaveTheOthersOut() {
        val text = FactorReport.insights(plan, debug, plan.stocks.filter { it.ticker == "GOOD3.SA" })
        assertTrue(text, text.contains("GOOD3.SA · Score") && text.contains("2026-01-15"))
        assertFalse(text, text.contains("LOSS3"))
    }

    @Test
    fun researchShowsNoShareCountsOrAmounts() {
        val rich = FactorModel.plan(mapOf("GOOD3.SA" to 4321.0), market, emptyMap(), null, emptyMap(), investment = 98765.0)
        val text = FactorReport.research(rich, debug) + FactorReport.insights(rich, debug)
        // Held 4,321 shares worth 43,210; the 98,765 buys 9,876 shares for 98,760.
        listOf("4321", "43,210", "43210", "98,765", "98765", "9876", "98,760").forEach { amount -> assertFalse(amount, text.contains(amount)) }
    }

    @Test
    fun whyNamesTheDriversAndCautions() {
        val bank = market[0].copy(ticker = "BANK4", grossProfitToAssets = null, roe = 0.3, roic = null, netDebtToEquity = null, marketCap = 9e9)
        val plan = FactorModel.plan(
            mapOf("BANK4.SA" to 1.0, "GOOD3.SA" to 3.0), market + bank,
            mapOf("BANK4.SA" to 0.05), 0.1, latestPrices = emptyMap(), investment = 0.0,
        )
        val lines = FactorReport.why(plan, plan.stocks.first { it.ticker == "BANK4.SA" })
        assertTrue(lines.toString(), lines[0].startsWith("Strongest metric: ROE 30.0% (0.83). Weakest: Mkt cap (R$ bn) 9.0 (0.17)"))
        assertTrue(lines.toString(), lines[1].contains("5.0% is 5.0 points below the Ibovespa's, so it scores 0.45."))
        assertTrue(lines.toString(), lines[2].startsWith("Weight: 25.0%"))
        assertEquals("Caution: profitability rests on ROE alone.", lines[3])
    }

    @Test
    fun whyGivesNoMomentumScoreToAnUnlistedStock() {
        val fund = FactorModel.plan(mapOf("FUND11.SA" to 1.0), market, mapOf("FUND11.SA" to 0.05), 0.1, mapOf("FUND11.SA" to 10.0), 0.0)
        assertTrue(FactorReport.why(fund, fund.stocks.single()).single().contains("not found on Fundamentus"))
    }

    @Test
    fun debugListsClosesTimingsAndPriceErrors() {
        val text = FactorReport.debug(plan, debug)
        assertTrue(text, text.contains("998") && text.contains("1200 ms"))
        assertTrue(text, text.contains("2025-12-31  9.5000"))
        assertTrue(text, text.contains("LOSS3.SA") && text.contains("HTTP 404"))
    }
}
