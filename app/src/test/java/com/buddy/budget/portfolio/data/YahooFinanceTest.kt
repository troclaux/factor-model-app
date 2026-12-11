package com.buddy.budget.portfolio.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class YahooFinanceTest {

    // 2024-04-15, 16 and 17 at 10:00 in São Paulo, with a 2:1 split on the 16th.
    private val body = """
        {"chart":{"result":[{"meta":{"gmtoffset":-10800},"timestamp":[1713186000,1713272400,1713358800],
        "events":{"splits":{"1713272400":{"date":1713272400,"numerator":2.0,"denominator":1.0}}},
        "indicators":{"quote":[{"close":[28.0,27.0,null]}],"adjclose":[{"adjclose":[24.0,23.5,null]}]}}],"error":null}}
    """

    @Test
    fun tradedPriceUndoesLaterSplits() {
        val series = YahooFinance.parseSeries(body, 200, LocalDate.of(2024, 5, 1))
        assertEquals(setOf(LocalDate.of(2024, 4, 15), LocalDate.of(2024, 4, 16)), series.keys)
        assertEquals(DailyClose(adjusted = 24.0, traded = 56.0), series[LocalDate.of(2024, 4, 15)])
        // The split day already trades at the new price.
        assertEquals(DailyClose(adjusted = 23.5, traded = 27.0), series[LocalDate.of(2024, 4, 16)])
    }

    @Test
    fun errorsCarryYahoosReasonAndTheHttpStatus() {
        val notFound = """{"chart":{"result":null,"error":{"code":"Not Found","description":"No data found"}}}"""
        val error = assertThrows(IllegalStateException::class.java) { YahooFinance.parseSeries(notFound, 404, LocalDate.of(2024, 5, 1)) }
        assertTrue(error.message!!, error.message!!.contains("No data found") && error.message!!.contains("404"))
    }
}
