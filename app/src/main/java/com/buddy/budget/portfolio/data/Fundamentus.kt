package com.buddy.budget.portfolio.data

import com.buddy.budget.i18n.tr
import com.buddy.budget.portfolio.model.StockFundamentals
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/** Every B3 stock's ratios from Fundamentus' public screener page, one request. */
object Fundamentus {

    const val URL_RESULTS = "https://www.fundamentus.com.br/resultado.php"

    suspend fun fetch(): List<StockFundamentals> = withContext(Dispatchers.IO) {
        val connection = URL(URL_RESULTS).openConnection() as HttpURLConnection
        connection.setRequestProperty("User-Agent", "Mozilla/5.0")
        // Always today's numbers: no cached copy from the phone or a proxy.
        connection.useCaches = false
        connection.setRequestProperty("Cache-Control", "no-cache")
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        val html = try {
            if (connection.responseCode !in 200..299) {
                throw IllegalStateException(tr("Fundamentus answered with HTTP %d.").format(connection.responseCode))
            }
            connection.inputStream.bufferedReader(Charsets.ISO_8859_1).use { it.readText() }
        } finally {
            connection.disconnect()
        }
        parse(html)
    }

    /** Parses the results table, reading columns by header name so a reordered table still works. */
    fun parse(html: String): List<StockFundamentals> {
        val headerTexts = Regex("<th.*?</th>", RegexOption.DOT_MATCHES_ALL).findAll(html).map { cellText(it.value) }.toList()
        val headers = headerTexts.map(::normalize)
        fun column(name: String): Int = headers.indexOf(normalize(name)).also { index ->
            if (index < 0) throw IllegalStateException(
                tr("The Fundamentus page changed: column \"%s\" is missing. Columns found: %s").format(name, headerTexts.joinToString().ifEmpty { tr("none") }),
            )
        }
        val ticker = column("Papel")
        val price = column("Cotação")
        val priceToEarnings = column("P/L")
        val priceToBook = column("P/VP")
        val priceToSales = column("PSR")
        val priceToAssets = column("P/Ativo")
        val evToEbit = column("EV/EBIT")
        val grossMargin = column("Mrg Bruta")
        val roic = column("ROIC")
        val roe = column("ROE")
        val liquidity = column("Liq.2meses")
        val equity = column("Patrim. Líq")
        val netDebtToEquity = column("Dív.Líq/ Patrim.")

        return Regex("<tr.*?</tr>", RegexOption.DOT_MATCHES_ALL).findAll(html).mapNotNull { row ->
            val cells = Regex("<td.*?</td>", RegexOption.DOT_MATCHES_ALL).findAll(row.value).map { cellText(it.value) }.toList()
            if (cells.size < headers.size) return@mapNotNull null
            fun number(index: Int) = parseBrazilianNumber(cells[index])
            val bookMultiple = number(priceToBook)
            val salesMultiple = number(priceToSales)
            val margin = number(grossMargin)
            val stockEquity = number(equity)
            StockFundamentals(
                ticker = cells[ticker].uppercase(),
                price = number(price),
                earningsYield = inverse(number(priceToEarnings)),
                bookToPrice = inverse(bookMultiple),
                ebitToEv = inverse(number(evToEbit)),
                // Gross profit / assets = (gross profit / revenue) × (market cap / assets) / (market cap / revenue).
                grossProfitToAssets = if (margin != 0.0 && salesMultiple != 0.0) margin * number(priceToAssets) / salesMultiple else null,
                roe = number(roe),
                roic = number(roic).takeIf { it != 0.0 },
                netDebtToEquity = number(netDebtToEquity).takeIf { it != 0.0 },
                equity = stockEquity,
                marketCap = if (bookMultiple != 0.0) bookMultiple * stockEquity else null,
                liquidity = number(liquidity),
                priceToSales = salesMultiple.takeIf { it != 0.0 },
                raw = headerTexts.zip(cells).toMap(),
            )
        }.toList().ifEmpty { throw IllegalStateException(tr("The Fundamentus page listed no stocks.")) }
    }

    /** Fundamentus shows 0 when a multiple is undefined, so 0 has no inverse. */
    private fun inverse(multiple: Double): Double? = if (multiple != 0.0) 1 / multiple else null

    private fun cellText(cell: String) = cell.replace(Regex("<[^>]*>"), "").trim()

    private fun normalize(header: String) = header.replace(Regex("\\s+"), "")

    /** "1.234,56" → 1234.56 and "12,3%" → 0.123; anything unreadable is 0, as Fundamentus shows missing values. */
    fun parseBrazilianNumber(text: String): Double {
        val percent = text.endsWith("%")
        val value = text.removeSuffix("%").replace(".", "").replace(",", ".").trim().toDoubleOrNull() ?: 0.0
        return if (percent) value / 100 else value
    }
}
