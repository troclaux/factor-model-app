package com.buddy.budget.portfolio.data

import com.buddy.budget.i18n.tr
import com.buddy.budget.portfolio.model.FiledLine
import com.buddy.budget.portfolio.model.FilingCheck
import com.buddy.budget.portfolio.model.FilingChecker
import com.buddy.budget.portfolio.model.FilingFigure
import com.buddy.budget.portfolio.model.FilingResults
import com.buddy.budget.portfolio.model.StockFundamentals
import com.google.gson.Gson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.LocalDate
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream

/**
 * The statements listed companies file with CVM, from its open data: one ZIP per kind of document and year, updated
 * weekly. Only the CSVs needed are downloaded out of each ZIP, and what was read from them is kept in [cache] until CVM
 * publishes a new version.
 */
class Cvm(private val cache: File, private val baseUrl: String = "https://dados.cvm.gov.br/dados/CIA_ABERTA/DOC") {

    /** Compares the held [stocks], by ticker as typed, with their filings. A failure is in the result, never thrown. */
    suspend fun check(stocks: Map<String, StockFundamentals>, today: LocalDate): FilingResults = withContext(Dispatchers.IO) {
        try {
            val registered = companiesByTicker(today)
            val companies = stocks.mapNotNull { (ticker, stock) -> companyOf(stock.ticker, registered)?.let { ticker to it } }.toMap()
            fun compare(lines: Map<String, List<FiledLine>>) = stocks.map { (ticker, stock) ->
                companies[ticker]?.let { FilingChecker.check(ticker, stock, lines[it].orEmpty()) } ?: FilingCheck(ticker, notCompared = FilingFigure.entries)
            }
            val consolidated = statements(companies.values.toSet(), today, consolidated = true)
            val checks = compare(consolidated)
            // The parent companies' statements are as big again, so they are only downloaded when they could settle something.
            val open = checks.filter { it.warnings.isNotEmpty() || it.notCompared.isNotEmpty() || it.behind != null }.mapNotNull { companies[it.ticker] }.toSet()
            if (open.isEmpty()) return@withContext FilingResults(checks)
            val parent = statements(open, today, consolidated = false)
            FilingResults(compare(companies.values.toSet().associateWith { consolidated[it].orEmpty() + parent[it].orEmpty() }))
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            FilingResults(emptyList(), exception.describe())
        }
    }

    /** CNPJ by ticker, from the registration forms; last year's fill in companies that haven't filed this year's yet. */
    private suspend fun companiesByTicker(today: LocalDate): Map<String, String> =
        listOf(today.year - 1, today.year).map { year ->
            read(Csv("FCA", "fca_cia_aberta", "valor_mobiliario", year), emptySet(), today) { header, cells ->
                // Usually "PETR4", but some companies leave the number out.
                Regex("\\b[A-Z][A-Z0-9]{3}\\d{0,2}\\b").findAll(cells[header.getValue("Codigo_Negociacao")].uppercase())
                    .map { Row(cells[header.getValue("CNPJ_Companhia")], ticker = it.value) }.toList()
            }
        }.flatten().associate { it.ticker!! to it.company }

    /** Exactly this ticker's company, or the one with another share class: they share the first four letters. */
    private fun companyOf(ticker: String, companies: Map<String, String>): String? =
        companies[ticker] ?: companies.entries.lastOrNull { it.key.take(4) == ticker.take(4) }?.value

    /** The lines [FilingChecker] reads, by CNPJ. */
    private suspend fun statements(companies: Set<String>, today: LocalDate, consolidated: Boolean): Map<String, List<FiledLine>> {
        val kind = if (consolidated) "con" else "ind"
        // Until every company files its first quarter, in May, the latest one may still be last year's.
        val firstYear = if (today.monthValue <= 5) today.year - 2 else today.year - 1
        val files = (firstYear..today.year).flatMap { year ->
            listOf("ITR", "DFP").flatMap { document ->
                listOfNotNull("DRE", "BPP".takeIf { year >= today.year - 1 }).map { Csv(document, "${document.lowercase()}_cia_aberta", "${it}_$kind", year) }
            }
        }
        val rows = coroutineScope {
            files.map { file ->
                async {
                    read(file, companies, today) { header, cells ->
                        val code = cells[header.getValue("CD_CONTA")]
                        val description = cells[header.getValue("DS_CONTA")]
                        if (!FilingChecker.reads(code, description)) return@read emptyList()
                        val scale = if (cells[header.getValue("ESCALA_MOEDA")] == "MIL") 1000 else 1
                        listOf(
                            Row(
                                cells[header.getValue("CNPJ_CIA")],
                                line = FiledLine(
                                    filedFor = cells[header.getValue("DT_REFER")],
                                    start = header["DT_INI_EXERC"]?.let { cells[it] },
                                    end = cells[header.getValue("DT_FIM_EXERC")],
                                    consolidated = consolidated,
                                    code = code,
                                    description = description,
                                    value = cells[header.getValue("VL_CONTA")].toDouble() * scale,
                                ),
                            ),
                        )
                    }
                }
            }.awaitAll().flatten()
        }
        return rows.groupBy({ it.company }, { it.line!! })
    }

    /** A CSV inside one of CVM's ZIPs. */
    private data class Csv(val document: String, val prefix: String, val content: String, val year: Int) {
        val zip get() = "$document/DADOS/${prefix}_$year.zip"
        val name get() = "${prefix}_${content}_$year.csv"
    }

    /** What was read of a CSV's line: a company's ticker or a line of its statements. */
    private data class Row(val company: String, val ticker: String? = null, val line: FiledLine? = null)

    /** The rows read from a CSV, the version of its ZIP and the companies they were read for. */
    private data class Stored(val version: String, val companies: Set<String>, val rows: List<Row>)

    /**
     * The rows [parse] makes of a CSV's lines, of [companies] only unless that is empty. Taken from the cache while CVM
     * still has the version it was read from. This year's file may not exist yet, which leaves no rows.
     */
    private fun read(csv: Csv, companies: Set<String>, today: LocalDate, parse: (Map<String, Int>, List<String>) -> List<Row>): List<Row> {
        val address = "$baseUrl/${csv.zip}"
        val (version, directory) = request(address, "bytes=-$DIRECTORY_BYTES") { it.getHeaderField("ETag").orEmpty() to it.inputStream.readBytes() }
            ?: if (csv.year == today.year) return emptyList() else throw IllegalStateException("CVM: ${csv.zip} (HTTP 404)")

        val file = File(cache, "${csv.name}.json")
        val stored = runCatching { Gson().fromJson(file.readText(), Stored::class.java) }.getOrNull()
        if (stored != null && version.isNotEmpty() && stored.version == version && stored.companies.containsAll(companies)) {
            return stored.rows.filter { companies.isEmpty() || it.company in companies }
        }

        val entry = entry(directory, csv.name) ?: throw IllegalStateException("CVM: " + tr("%s is not in %s").format(csv.name, csv.zip))
        // The local header is a little longer than the directory says, so a margin is asked for past the end.
        val range = "bytes=${entry.first}-${entry.first + entry.second + HEADER_MARGIN}"
        val rows = request(address, range, version) { connection ->
            connection.inputStream.use { stream -> parse(content(stream), companies, parse) }
        } ?: throw IllegalStateException("CVM: ${csv.zip} (HTTP 404)")
        cache.mkdirs()
        file.writeText(Gson().toJson(Stored(version, companies, rows)))
        return rows
    }

    private fun parse(csv: InputStream, companies: Set<String>, parse: (Map<String, Int>, List<String>) -> List<Row>): List<Row> =
        csv.bufferedReader(Charsets.ISO_8859_1).useLines { lines ->
            val remaining = lines.iterator()
            val header = remaining.next().split(";").withIndex().associate { (index, name) -> name to index }
            // The CNPJ is always the first column; the files are too big to split every line.
            remaining.asSequence().filter { companies.isEmpty() || it.substringBefore(';') in companies }
                .flatMap { parse(header, it.split(";")) }.toList()
        }

    /** Part of a file, or null when it doesn't exist. With a [version], fails if the file changed since. */
    private fun <Value> request(address: String, range: String, version: String = "", read: (HttpURLConnection) -> Value): Value? {
        val connection = URL(address).openConnection() as HttpURLConnection
        connection.setRequestProperty("Range", range)
        // A weak version (W/"...") can't be used to ask for part of a file.
        if (version.startsWith("\"")) connection.setRequestProperty("If-Range", version)
        connection.useCaches = false
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        try {
            return when (val status = connection.responseCode) {
                HttpURLConnection.HTTP_PARTIAL -> read(connection)
                HttpURLConnection.HTTP_NOT_FOUND -> null
                else -> throw IllegalStateException("CVM: " + tr("unexpected response") + " (HTTP $status)")
            }
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        /** The list of files at the end of a ZIP; CVM's take about 2 KB. */
        const val DIRECTORY_BYTES = 65_536
        const val HEADER_MARGIN = 1024

        /** Where a file starts in the ZIP and its compressed size, from the list of files at the ZIP's end. */
        fun entry(directory: ByteArray, name: String): Pair<Long, Long>? {
            val buffer = ByteBuffer.wrap(directory).order(ByteOrder.LITTLE_ENDIAN)
            return (0..directory.size - 46).firstNotNullOfOrNull { position ->
                if (buffer.getInt(position) != 0x02014b50) return@firstNotNullOfOrNull null
                val length = buffer.getShort(position + 28).toInt()
                if (position + 46 + length > directory.size || String(directory, position + 46, length, Charsets.ISO_8859_1) != name) return@firstNotNullOfOrNull null
                fun unsigned(offset: Int) = buffer.getInt(position + offset).toLong() and 0xffffffffL
                unsigned(42) to unsigned(20)
            }
        }

        /** The decompressed file whose local header [zip] is at. */
        fun content(zip: InputStream): InputStream {
            val header = ByteArray(30).also { DataInputStream(zip).readFully(it) }
            val sizes = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
            DataInputStream(zip).readFully(ByteArray(sizes.getShort(26) + sizes.getShort(28)))
            return InflaterInputStream(zip, Inflater(true), 65_536)
        }
    }
}
