package com.buddy.budget.portfolio.model

/** One stock you hold at its latest price. [weight] is its share of the value of all priced holdings. */
data class HoldingValue(val ticker: String, val shares: Double, val price: Double, val value: Double, val weight: Double)

/** Values [holdings] (share counts by ticker) at [prices], largest first. Stocks without a price are left out. */
fun valueHoldings(holdings: Map<String, Double>, prices: Map<String, Double>): List<HoldingValue> {
    val priced = holdings.filterKeys { it in prices }
    val total = priced.entries.sumOf { (ticker, shares) -> shares * prices.getValue(ticker) }
    return priced.map { (ticker, shares) ->
        val price = prices.getValue(ticker)
        HoldingValue(ticker, shares, price, shares * price, shares * price / total)
    }.sortedByDescending { it.value }
}
