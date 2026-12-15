package com.buddy.budget.portfolio.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class FactorModelTest {

    private fun stock(
        ticker: String,
        price: Double = 10.0,
        earningsYield: Double? = 0.1,
        bookToPrice: Double? = 0.5,
        ebitToEv: Double? = 0.1,
        grossProfitToAssets: Double? = 0.2,
        roe: Double = 0.15,
        roic: Double? = 0.1,
        netDebtToEquity: Double? = 0.5,
        equity: Double = 1e9,
        marketCap: Double? = 2e9,
        liquidity: Double = 5e6,
    ) = StockFundamentals(ticker, price, earningsYield, bookToPrice, ebitToEv, grossProfitToAssets, roe, roic, netDebtToEquity, equity, marketCap, liquidity)

    @Test
    fun momentumSkipsAFullMonthOnAnyDay() {
        // End of Nov 2025 is 100, end of Oct 2026 is 120, end of Nov 2026 (the skipped month) is 500.
        val prices = listOf(100.0) + List(10) { 110.0 } + listOf(120.0, 500.0)
        val completed = prices.mapIndexed { month, price -> YearMonth.of(2025, 11).plusMonths(month.toLong()).atEndOfMonth() to price }
        // On the 1st before trading there is no December close yet; later there is one and it must not shift the window.
        assertEquals(0.2, FactorModel.momentum12to1(completed, LocalDate.of(2026, 12, 1))!!, 1e-9)
        listOf(1, 12, 31).forEach { day ->
            val today = LocalDate.of(2026, 12, day)
            assertEquals(0.2, FactorModel.momentum12to1(completed + (today to 900.0), today)!!, 1e-9)
        }
        val today = LocalDate.of(2026, 12, 12)
        assertNull(FactorModel.momentum12to1(completed.drop(1) + (today to 900.0), today))
    }

    @Test
    fun percentileCountsTiesAsHalf() {
        val reference = listOf(1.0, 2.0, 3.0, 4.0)
        assertEquals(0.0, FactorModel.percentile(0.5, reference), 1e-9)
        assertEquals(0.625, FactorModel.percentile(3.0, reference), 1e-9)
        assertEquals(1.0, FactorModel.percentile(9.0, reference), 1e-9)
    }

    @Test
    fun scoresAgainstOnlyTheLiquidMarket() {
        val market = listOf(
            stock("CHEAP3", earningsYield = 0.2, bookToPrice = 1.0, ebitToEv = 0.2),
            stock("DEAR3", earningsYield = 0.05, bookToPrice = 0.2, ebitToEv = 0.05),
            // Illiquid: would be the cheapest, but is not part of the reference market.
            stock("TINY3", earningsYield = 0.9, bookToPrice = 9.0, ebitToEv = 0.9, liquidity = 10_000.0),
        )
        val plan = FactorModel.plan(mapOf("CHEAP3.SA" to 10.0, "DEAR3.SA" to 10.0), market, emptyMap(), null, emptyMap(), 0.0)
        assertEquals(2, plan.marketSize)
        val cheap = plan.stocks.first { it.ticker == "CHEAP3.SA" }.scores!!
        val dear = plan.stocks.first { it.ticker == "DEAR3.SA" }.scores!!
        assertEquals(0.75, cheap.value!!, 1e-9)
        assertEquals(0.25, dear.value!!, 1e-9)
        assertNull(cheap.momentum)
    }

    @Test
    fun countsEachCompanyOnceInTheMarket() {
        val market = listOf(
            stock("CHEAP3", earningsYield = 0.2, bookToPrice = 1.0, ebitToEv = 0.2),
            // Two classes of the same company: only the most traded one, DEAR4, is part of the market.
            stock("DEAR3", earningsYield = 0.05, bookToPrice = 0.2, ebitToEv = 0.05, liquidity = 2e6),
            stock("DEAR4", earningsYield = 0.05, bookToPrice = 0.2, ebitToEv = 0.05, liquidity = 9e6),
        )
        val plan = FactorModel.plan(mapOf("CHEAP3.SA" to 10.0, "DEAR3.SA" to 10.0), market, emptyMap(), null, emptyMap(), 0.0)
        assertEquals(2, plan.marketSize)
        assertEquals(0.75, plan.stocks.first { it.ticker == "CHEAP3.SA" }.scores!!.value!!, 1e-9)
        // A class left out of the market is still scored against it.
        assertEquals(0.25, plan.stocks.first { it.ticker == "DEAR3.SA" }.scores!!.value!!, 1e-9)
        assertEquals((0.2 + 0.05) / 2, plan.marketMedians.getValue(Metric.EARNINGS_YIELD), 1e-9)
    }

    @Test
    fun missingRoicAndDebtAreLeftOutOfTheScoreAndTheMarket() {
        val market = listOf(
            stock("BANK4", grossProfitToAssets = null, roe = 0.2, roic = null, netDebtToEquity = null),
            stock("AAAA3", roe = 0.1, roic = 0.1, netDebtToEquity = 0.5),
            stock("BBBB3", roe = 0.3, roic = 0.3, netDebtToEquity = 0.1),
        )
        val plan = FactorModel.plan(mapOf("BANK4.SA" to 1.0, "BBBB3.SA" to 1.0), market, emptyMap(), null, emptyMap(), 0.0)
        val profitability = plan.stocks.associate { it.ticker to it.scores!!.profitability!! }
        // ROE only: the median of three.
        assertEquals(0.5, profitability.getValue("BANK4.SA"), 1e-9)
        // Gross profit 0.5, ROE 2.5 of 3, and ROIC and debt 1.5 of 2: the bank is not in those two references.
        assertEquals((0.5 + 2.5 / 3 + 0.75 + 0.75) / 4, profitability.getValue("BBBB3.SA"), 1e-9)
    }

    @Test
    fun metricsCarryTheirScoreAndTheMarketMedian() {
        val market = listOf(stock("AAAA3", roe = 0.1, marketCap = 1e9), stock("BBBB3", roe = 0.2, marketCap = 2e9), stock("CCCC3", roe = 0.6, marketCap = 9e9))
        val plan = FactorModel.plan(mapOf("AAAA3.SA" to 1.0), market, emptyMap(), null, emptyMap(), 0.0)
        assertEquals(0.2, plan.marketMedians.getValue(Metric.ROE), 1e-9)
        assertEquals(2e9, plan.marketMedians.getValue(Metric.MARKET_CAP), 1e-3)
        val scores = plan.stocks.single().metrics.associate { it.metric to it.score }
        assertEquals(0.5 / 3, scores.getValue(Metric.ROE), 1e-9)
        // The smallest company gets the best size score.
        assertEquals(2.5 / 3, scores.getValue(Metric.MARKET_CAP), 1e-9)
    }

    @Test
    fun momentumIsGradedByTheLeadOverTheIndex() {
        val market = listOf(stock("UPUP3"), stock("DOWN3"))
        val plan = FactorModel.plan(
            mapOf("UPUP3.SA" to 1.0, "DOWN3.SA" to 1.0), market,
            momentum = mapOf("UPUP3.SA" to 0.3, "DOWN3.SA" to -0.1), indexMomentum = 0.1, latestPrices = emptyMap(), investment = 0.0,
        )
        assertEquals(0.7, plan.stocks.first { it.ticker == "UPUP3.SA" }.scores!!.momentum!!, 1e-9)
        assertEquals(0.3, plan.stocks.first { it.ticker == "DOWN3.SA" }.scores!!.momentum!!, 1e-9)
        assertEquals(0.5, FactorModel.momentumScore(0.1, 0.1), 1e-9)
        assertEquals(1.0, FactorModel.momentumScore(0.9, 0.1), 0.0)
        assertEquals(0.0, FactorModel.momentumScore(-0.6, 0.1), 0.0)
    }

    @Test
    fun junkAndUnknownStocksGetNoTargetOrMoney() {
        val market = listOf(stock("GOOD3"), stock("LOSS3", earningsYield = -0.05), stock("NEGE3", equity = -1e6))
        val plan = FactorModel.plan(
            mapOf("GOOD3.SA" to 1.0, "LOSS3.SA" to 1.0, "NEGE3.SA" to 1.0, "SOME11.SA" to 1.0), market,
            emptyMap(), null, latestPrices = mapOf("SOME11.SA" to 100.0), investment = 1000.0,
        )
        val byTicker = plan.stocks.associateBy { it.ticker }
        assertEquals(FactorStatus.OK, byTicker.getValue("GOOD3.SA").status)
        assertEquals(FactorStatus.JUNK, byTicker.getValue("LOSS3.SA").status)
        assertEquals(FactorStatus.JUNK, byTicker.getValue("NEGE3.SA").status)
        assertEquals(FactorStatus.NO_DATA, byTicker.getValue("SOME11.SA").status)
        assertEquals(1.0, byTicker.getValue("GOOD3.SA").targetWeight, 1e-9)
        listOf("LOSS3.SA", "NEGE3.SA", "SOME11.SA").forEach { ticker ->
            assertEquals(0.0, byTicker.getValue(ticker).targetWeight, 0.0)
            assertEquals(0, byTicker.getValue(ticker).sharesToBuy)
        }
        // The unknown stock is still valued at its Yahoo close: 3 × 10 + 100 = 130 held.
        assertEquals(100.0 / 130.0, byTicker.getValue("SOME11.SA").currentWeight, 1e-9)
    }

    @Test
    fun targetWeightsFollowScoresAndSumToOne() {
        val market = listOf(
            stock("BEST3", earningsYield = 0.3, bookToPrice = 2.0, ebitToEv = 0.3, roe = 0.4, roic = 0.3, marketCap = 1e8),
            stock("MIDD3"),
            stock("WORS3", earningsYield = 0.01, bookToPrice = 0.1, ebitToEv = 0.01, roe = 0.01, roic = 0.01, marketCap = 1e11),
        )
        val plan = FactorModel.plan(mapOf("BEST3.SA" to 1.0, "MIDD3.SA" to 1.0, "WORS3.SA" to 1.0), market, emptyMap(), null, emptyMap(), 0.0)
        val weights = plan.stocks.associate { it.ticker to it.targetWeight }
        assertEquals(1.0, weights.values.sum(), 1e-9)
        assertTrue(weights.getValue("BEST3.SA") > weights.getValue("MIDD3.SA"))
        assertTrue(weights.getValue("MIDD3.SA") > weights.getValue("WORS3.SA"))
        // Targets follow the squared score.
        val composites = plan.stocks.associate { it.ticker to it.scores!!.composite!! }
        val squaredRatio = (composites.getValue("BEST3.SA") / composites.getValue("MIDD3.SA")).let { it * it }
        assertEquals(squaredRatio, weights.getValue("BEST3.SA") / weights.getValue("MIDD3.SA"), 1e-9)
        assertEquals("BEST3.SA", plan.stocks.first().ticker)
    }

    @Test
    fun buysOnlyBelowTargetAndNeverExceedsTheMoney() {
        // Two identical stocks, so each targets 50%. AAAA3 holds 1000 (100 shares × 10), BBBB3 holds nothing.
        val market = listOf(stock("AAAA3", price = 10.0), stock("BBBB3", price = 10.0))
        val plan = FactorModel.plan(mapOf("AAAA3.SA" to 100.0, "BBBB3.SA" to 0.5), market, emptyMap(), null, emptyMap(), investment = 405.0)
        val byTicker = plan.stocks.associateBy { it.ticker }
        // Target per stock: (1000 + 5 + 405) / 2 = 705; BBBB3 is 700 short, AAAA3 is over target.
        assertEquals(0, byTicker.getValue("AAAA3.SA").sharesToBuy)
        assertEquals(40, byTicker.getValue("BBBB3.SA").sharesToBuy)
        assertEquals(400.0, plan.spent, 1e-9)
        assertEquals(5.0, plan.leftover, 1e-9)
        assertTrue(plan.stocks.all { it.sharesToBuy >= 0 })
    }

    @Test
    fun spreadsMoneyAcrossTheLargestGaps() {
        val market = listOf(stock("AAAA3", price = 10.0), stock("BBBB3", price = 10.0))
        val plan = FactorModel.plan(mapOf("AAAA3.SA" to 10.0, "BBBB3.SA" to 10.0), market, emptyMap(), null, emptyMap(), investment = 200.0)
        val byTicker = plan.stocks.associateBy { it.ticker }
        assertEquals(10, byTicker.getValue("AAAA3.SA").sharesToBuy)
        assertEquals(10, byTicker.getValue("BBBB3.SA").sharesToBuy)
        assertEquals(0.5, byTicker.getValue("AAAA3.SA").weightAfter, 1e-9)
    }

    @Test
    fun stopsWhenNoShareFits() {
        val market = listOf(stock("PRCY3", price = 300.0))
        val plan = FactorModel.plan(mapOf("PRCY3.SA" to 1.0), market, emptyMap(), null, emptyMap(), investment = 250.0)
        assertEquals(0, plan.stocks.single().sharesToBuy)
        assertEquals(250.0, plan.leftover, 1e-9)
    }

    @Test
    fun ordersUseTheLatestPriceOverThePreviousClose() {
        val plan = FactorModel.plan(
            mapOf("ONLY3.SA" to 1.0), listOf(stock("ONLY3", price = 10.0)),
            emptyMap(), null, latestPrices = mapOf("ONLY3.SA" to 20.0), investment = 100.0,
        )
        val only = plan.stocks.single()
        assertEquals(20.0, only.price!!, 0.0)
        assertEquals(5, only.sharesToBuy)
        assertEquals(20.0, plan.currentValue, 0.0)
        assertEquals(120.0, plan.valueAfter, 0.0)
    }
}
