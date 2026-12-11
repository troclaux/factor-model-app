package com.buddy.budget.portfolio.data

import com.buddy.budget.portfolio.model.Frequency
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.temporal.IsoFields
import com.buddy.budget.i18n.tr

/** Aligned adjusted closes: one row per date, one column per ticker. */
data class PriceTable(
    val tickers: List<String>,
    val dates: List<LocalDate>,
    val prices: Array<DoubleArray>,
)

/** [adjusted] for dividends and splits, to measure returns; [traded] is the price the stock actually closed at that day. */
data class DailyClose(val adjusted: Double, val traded: Double)

object YahooFinance {

    /**
     * Fetches daily adjusted closes in [start, end), aligns them by date and keeps the last close of
     * each week or month for those frequencies. Resampling daily data (instead of asking Yahoo for
     * weekly/monthly bars) keeps an unfinished last week or month exact: Yahoo's own bar for it does
     * not close on the last day before `end`.
     */
    suspend fun fetchPrices(tickers: List<String>, start: LocalDate, end: LocalDate, frequency: Frequency): PriceTable {
        val outcomes = coroutineScope {
            tickers.map { ticker -> async(Dispatchers.IO) { ticker to runCatching { fetchSeries(ticker, start, end) } } }.awaitAll()
        }
        // Report every ticker that failed, not just the first.
        val failures = outcomes.mapNotNull { (_, outcome) -> outcome.exceptionOrNull()?.describe() }
        if (failures.isNotEmpty()) throw IllegalStateException(failures.joinToString("\n"))
        val series = outcomes.associate { (ticker, outcome) -> ticker to outcome.getOrThrow().mapValues { (_, close) -> close.adjusted } }
        val table = resample(align(tickers, series), frequency)
        if (table.dates.size < 3) {
            val coverage = series.map { (ticker, closes) -> "$ticker: " + tr("%d closes, %s to %s").format(closes.size, closes.keys.first(), closes.keys.last()) }
            throw IllegalStateException(
                tr("Not enough overlapping data: got %d prices. Try a longer period.").format(table.dates.size) + "\n" + coverage.joinToString("\n"),
            )
        }
        return table
    }

    /** Keeps the last row of each ISO week or calendar month; daily data is returned unchanged. */
    fun resample(table: PriceTable, frequency: Frequency): PriceTable {
        val periodOf: (LocalDate) -> Any = when (frequency) {
            Frequency.DAILY -> return table
            Frequency.WEEKLY -> { date -> date.get(IsoFields.WEEK_BASED_YEAR) to date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR) }
            Frequency.MONTHLY -> { date -> YearMonth.from(date) }
        }
        val lastRows = table.dates.indices.filter { row -> row == table.dates.lastIndex || periodOf(table.dates[row + 1]) != periodOf(table.dates[row]) }
        return PriceTable(table.tickers, lastRows.map { table.dates[it] }, Array(lastRows.size) { table.prices[lastRows[it]] })
    }

    /**
     * Latest yield of a Yahoo yield ticker (e.g. ^IRX, ^TNX) as a decimal, from the 30 days before
     * [end] (exclusive). Yahoo quotes these in percent (4.25 = 4.25%).
     */
    suspend fun fetchRiskFreeRate(ticker: String, end: LocalDate): Double = withContext(Dispatchers.IO) {
        fetchSeries(ticker, end.minusDays(30), end).values.last().adjusted / 100.0
    }

    /** One ticker's daily closes in [start, end), oldest first. */
    suspend fun fetchHistory(ticker: String, start: LocalDate, end: LocalDate): List<Pair<LocalDate, DailyClose>> =
        withContext(Dispatchers.IO) { fetchSeries(ticker, start, end).toList() }

    private fun fetchSeries(ticker: String, start: LocalDate, end: LocalDate): Map<LocalDate, DailyClose> {
        val period1 = start.atStartOfDay(ZoneOffset.UTC).toEpochSecond()
        val period2 = end.atStartOfDay(ZoneOffset.UTC).toEpochSecond()
        val url = URL(
            "https://query2.finance.yahoo.com/v8/finance/chart/${URLEncoder.encode(ticker, "UTF-8")}" +
                "?period1=$period1&period2=$period2&interval=1d&events=div,splits"
        )
        return try {
            downloadSeries(url, end)
        } catch (exception: Exception) {
            throw IllegalStateException("$ticker: ${exception.describe()} · $url", exception)
        }
    }

    private fun downloadSeries(url: URL, end: LocalDate): Map<LocalDate, DailyClose> {
        val connection = url.openConnection() as HttpURLConnection
        connection.setRequestProperty("User-Agent", "Mozilla/5.0")
        connection.useCaches = false
        connection.setRequestProperty("Cache-Control", "no-cache")
        connection.connectTimeout = 15_000
        connection.readTimeout = 15_000
        val status: Int
        val body = try {
            status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            stream?.bufferedReader()?.use { it.readText() } ?: ""
        } finally {
            connection.disconnect()
        }
        return parseSeries(body, status, end)
    }

    /** Reads the chart response. Yahoo divides past closes by later splits and bonus shares; [DailyClose.traded] undoes that. */
    fun parseSeries(body: String, status: Int, end: LocalDate): Map<LocalDate, DailyClose> {
        val chart = runCatching { JsonParser.parseString(body).asJsonObject.getAsJsonObject("chart") }.getOrNull()
            ?: throw IllegalStateException(tr("unexpected response from Yahoo Finance") + " (HTTP $status)")
        val result = chart.get("result")?.takeIf { it.isJsonArray }?.asJsonArray?.firstOrNull()?.asJsonObject
        if (result == null) {
            val description = chart.get("error")?.takeIf { it.isJsonObject }?.asJsonObject?.get("description")?.asString
            throw IllegalStateException("${description ?: tr("no data returned")} (HTTP $status)")
        }
        val timestamps = result.getAsJsonArray("timestamp")
            ?: throw IllegalStateException(tr("no data in the selected window"))
        val indicators = result.getAsJsonObject("indicators")
        val adjustedCloses = indicators.getAsJsonArray("adjclose")[0].asJsonObject.getAsJsonArray("adjclose")
        val closes = indicators.getAsJsonArray("quote")[0].asJsonObject.getAsJsonArray("close")
        val offsetSeconds = result.getAsJsonObject("meta").get("gmtoffset")?.asInt ?: 0

        fun dateOf(seconds: Long) = Instant.ofEpochSecond(seconds + offsetSeconds).atZone(ZoneOffset.UTC).toLocalDate()
        val splits = result.getAsJsonObject("events")?.getAsJsonObject("splits")?.entrySet().orEmpty().map { (_, event) ->
            val split = event.asJsonObject
            dateOf(split.get("date").asLong) to split.get("numerator").asDouble / split.get("denominator").asDouble
        }

        val series = sortedMapOf<LocalDate, DailyClose>()
        for (index in 0 until timestamps.size()) {
            if (adjustedCloses[index].isJsonNull || closes[index].isJsonNull) continue
            val date = dateOf(timestamps[index].asLong)
            val laterSplits = splits.filter { (splitDate, _) -> splitDate > date }.fold(1.0) { product, (_, ratio) -> product * ratio }
            if (date < end) series[date] = DailyClose(adjustedCloses[index].asDouble, closes[index].asDouble * laterSplits)
        }
        if (series.isEmpty()) throw IllegalStateException(tr("no data in the selected window"))
        return series
    }

    /** Outer-join on date, forward-fill single gaps, then drop rows still missing a price. */
    private fun align(tickers: List<String>, series: Map<String, Map<LocalDate, Double>>): PriceTable {
        val allDates = series.values.flatMap { it.keys }.toSortedSet().toList()
        val filled = tickers.map { ticker ->
            val values = series.getValue(ticker)
            val column = arrayOfNulls<Double>(allDates.size)
            allDates.forEachIndexed { row, date ->
                column[row] = values[date] ?: if (row > 0 && values.containsKey(allDates[row - 1])) column[row - 1] else null
            }
            column
        }
        val keptRows = allDates.indices.filter { row -> filled.all { it[row] != null } }
        return PriceTable(
            tickers = tickers,
            dates = keptRows.map { allDates[it] },
            prices = Array(keptRows.size) { row -> DoubleArray(tickers.size) { col -> filled[col][keptRows[row]]!! } },
        )
    }
}
