package com.buddy.budget.portfolio.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class FundamentusTest {

    private val headers = listOf(
        "Papel", "Cotação", "P/L", "P/VP", "PSR", "Div.Yield", "P/Ativo", "P/Cap.Giro", "P/EBIT", "P/Ativ Circ.Liq",
        "EV/EBIT", "EV/EBITDA", "Mrg Bruta", "Mrg Ebit", "Mrg. Líq.", "Liq. Corr.", "ROIC", "ROE", "Liq.2meses",
        "Patrim. Líq", "Dív.Líq/ Patrim.", "Cresc. Rec.5a",
    )

    private fun page(headers: List<String>, rows: List<List<String>>) = buildString {
        append("<table id=\"resultado\"><thead><tr>")
        headers.forEach { append("<th class=\"x\"><a href=\"#\" title=\"t\">$it</a></th>") }
        append("</tr></thead><tbody>")
        rows.forEach { row ->
            append("<tr>\n")
            row.forEachIndexed { index, cell ->
                append(if (index == 0) "<td><span class=\"tips\"><a href=\"detalhes.php?papel=$cell\">$cell</a></span></td>\n" else "<td>$cell</td>\n")
            }
            append("</tr>\n")
        }
        append("</tbody></table>")
    }

    private val sampleRow = listOf(
        "AAAA3", "20,00", "10,00", "2,00", "1,000", "3,00%", "0,500", "5,00", "8,00", "-1,00",
        "8,00", "6,00", "40,00%", "20,00%", "10,00%", "1,50", "15,00%", "20,00%", "2.000.000,00",
        "1.000.000.000,00", "0,30", "5,00%",
    )

    @Test
    fun parsesBrazilianNumbers() {
        assertEquals(1234.56, Fundamentus.parseBrazilianNumber("1.234,56"), 1e-9)
        assertEquals(0.123, Fundamentus.parseBrazilianNumber("12,30%"), 1e-9)
        assertEquals(-0.0175, Fundamentus.parseBrazilianNumber("-1,75%"), 1e-9)
        assertEquals(0.0, Fundamentus.parseBrazilianNumber(""), 0.0)
    }

    @Test
    fun derivesRatiosFromARow() {
        val stock = Fundamentus.parse(page(headers, listOf(sampleRow))).single()
        assertEquals("AAAA3", stock.ticker)
        assertEquals(20.0, stock.price, 1e-9)
        assertEquals(0.1, stock.earningsYield!!, 1e-9)
        assertEquals(0.5, stock.bookToPrice!!, 1e-9)
        assertEquals(0.125, stock.ebitToEv!!, 1e-9)
        // 40% margin × 0.5 price/assets ÷ 1.0 price/sales.
        assertEquals(0.2, stock.grossProfitToAssets!!, 1e-9)
        assertEquals(0.2, stock.roe, 1e-9)
        assertEquals(0.15, stock.roic!!, 1e-9)
        assertEquals(0.3, stock.netDebtToEquity!!, 1e-9)
        assertEquals(2.0e9, stock.marketCap!!, 1e-3)
        assertEquals(2.0e6, stock.liquidity, 1e-6)
        assertEquals("0,30", stock.raw["Dív.Líq/ Patrim."])
    }

    @Test
    fun zeroMultiplesAreMissing() {
        val bank = sampleRow.toMutableList().apply {
            this[2] = "0,00" // P/L
            this[12] = "0,00%" // Mrg Bruta
            this[16] = "0,00%" // ROIC
            this[20] = "0,00" // Dív.Líq/ Patrim.
        }
        val stock = Fundamentus.parse(page(headers, listOf(bank))).single()
        assertNull(stock.earningsYield)
        assertNull(stock.grossProfitToAssets)
        assertNull(stock.roic)
        assertNull(stock.netDebtToEquity)
    }

    @Test
    fun readsColumnsByNameWhenReordered() {
        val order = headers.indices.reversed()
        val stock = Fundamentus.parse(page(order.map { headers[it] }, listOf(order.map { sampleRow[it] }))).single()
        assertEquals("AAAA3", stock.ticker)
        assertEquals(0.1, stock.earningsYield!!, 1e-9)
    }

    @Test
    fun missingColumnFailsClearly() {
        val error = assertThrows(IllegalStateException::class.java) {
            Fundamentus.parse(page(headers - "EV/EBIT", listOf(sampleRow.drop(1))))
        }
        assertTrue(error.message!!.contains("EV/EBIT"))
    }

    @Test
    fun pageWithoutStocksFailsClearly() {
        assertThrows(IllegalStateException::class.java) { Fundamentus.parse(page(headers, emptyList())) }
    }
}
