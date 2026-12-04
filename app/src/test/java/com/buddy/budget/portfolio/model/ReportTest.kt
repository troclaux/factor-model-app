package com.buddy.budget.portfolio.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ReportTest {

    private val prices = PortfolioMathTest.PRICES
    private val dates = List(prices.size) { LocalDate.of(2023, 1, 31).plusMonths(it.toLong()) }

    private fun analyze(allowShort: Boolean, prices: Matrix = this.prices) = Analysis.run(
        dates = dates.take(prices.size),
        prices = prices,
        tickers = listOf("AAA", "BBB", "CCC", "DDD"),
        marketProxy = "MKT",
        riskFreeRate = 0.03,
        riskFreeSource = "entered",
        allowShort = allowShort,
        frequency = Frequency.MONTHLY,
        current = PortfolioInput(InputMode.WEIGHTS, mapOf("AAA" to "50", "BBB" to "50")),
        hypothetical = PortfolioInput(InputMode.SHARES, mapOf("CCC" to "10", "DDD" to "5")),
    )

    @Test
    fun reportCoversEverySection() {
        val result = analyze(allowShort = true)
        assertEquals(true, result.tangencyVerified)
        val text = Report.text(result, riskAversion = 3.0, capital = 10_000.0)
        listOf(
            "Status: PASS", "Pearson Correlation Matrix", "Betas", "E[r] = 3.00%", "CML Allocations",
            "Capital Allocation", "My portfolio", "Hypothetical", "Risk-free rate: 3.00% (entered)",
        ).forEach { assertTrue("missing $it", text.contains(it)) }
    }

    @Test
    fun verificationIsSkippedWithoutShorts() {
        val result = analyze(allowShort = false)
        assertEquals(null, result.tangencyVerified)
        assertTrue(!Report.text(result, null, null).contains("Verification"))
    }

    @Test
    fun intermediateShowsLastRowsAndCovariance() {
        val text = Report.intermediate(analyze(allowShort = true))
        assertTrue(text.contains("Closing prices (last 5 of ${prices.size} rows)"))
        assertTrue(text.contains("Monthly returns (last 5 of ${prices.size - 1} rows)"))
        assertTrue(text.contains(dates.last().toString()))
        assertTrue(text.contains("Annualized covariance matrix"))
    }

    @Test
    fun portfoliosEnteredAsSharesShowTheCounts() {
        val result = analyze(allowShort = true)
        assertEquals(null, result.current!!.shares)
        val text = Report.text(result, null, null)
        assertTrue(text.contains(Regex("CCC +\\S+% +10 shares")))
        assertTrue(text.contains(Regex("AAA +\\S+% +0 shares")))
    }

    @Test
    fun tooFewReturnsForTheAssetsIsExplained() {
        // 4 prices give 3 returns for 4 assets: the covariance matrix is singular.
        val error = assertThrows(IllegalArgumentException::class.java) { analyze(allowShort = false, prices = prices.take(4).toTypedArray()) }
        assertEquals(
            "Only 3 returns for 4 assets: the covariance matrix needs more returns than assets. Use a longer period or a higher frequency.",
            error.message,
        )
    }

    @Test
    fun constantPriceIsNamed() {
        val flatSecondAsset = Array(prices.size) { row -> prices[row].copyOf().also { it[1] = 10.0 } }
        val error = assertThrows(IllegalArgumentException::class.java) { analyze(allowShort = false, prices = flatSecondAsset) }
        assertTrue(error.message!!.startsWith("No price change in the period for BBB"))
    }
}
