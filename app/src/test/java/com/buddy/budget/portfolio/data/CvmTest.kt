package com.buddy.budget.portfolio.data

import com.buddy.budget.portfolio.model.FilingFigure
import com.buddy.budget.portfolio.model.StockFundamentals
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.time.LocalDate
import java.util.Collections
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.concurrent.thread

/** Serves small ZIPs laid out like CVM's, with invented companies, in parts as CVM does. */
class CvmTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val server = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
    private val files = mutableMapOf<String, ByteArray>()
    private var version = "\"v1\""
    private var failing = false
    /** "path range" of each request. */
    private val requests = Collections.synchronizedList(mutableListOf<String>())
    private val serving = thread { while (!server.isClosed) runCatching { server.accept() }.onSuccess { thread { answer(it) } } }

    private val cvm by lazy { Cvm(folder.root, "http://127.0.0.1:${server.localPort}") }
    private val today = LocalDate.of(2026, 12, 29)

    @After
    fun stop() {
        server.close()
        serving.join()
    }

    private fun answer(socket: Socket) = socket.use {
        val lines = generateSequence(socket.getInputStream().bufferedReader()::readLine).takeWhile { it.isNotEmpty() }.toList()
        val path = lines.first().split(" ")[1].removePrefix("/")
        val range = lines.first { it.startsWith("Range: ") }.removePrefix("Range: bytes=")
        requests += "$path $range"
        val file = files[path]
        val (status, body) = when {
            failing -> 500 to ByteArray(0)
            file == null -> 404 to ByteArray(0)
            range.startsWith("-") -> 206 to file.copyOfRange(maxOf(0, file.size - range.drop(1).toInt()), file.size)
            else -> range.split("-").map { it.toInt() }.let { (from, to) -> 206 to file.copyOfRange(from, minOf(to + 1, file.size)) }
        }
        socket.getOutputStream().write("HTTP/1.1 $status X\r\nETag: $version\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray() + body)
    }

    private fun zip(vararg contents: Pair<String, String>) = ByteArrayOutputStream().also { bytes ->
        ZipOutputStream(bytes).use { zip ->
            contents.forEach { (name, text) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray(Charsets.ISO_8859_1))
                zip.closeEntry()
            }
        }
    }.toByteArray()

    private val incomeHeader = "CNPJ_CIA;DT_REFER;VERSAO;DENOM_CIA;CD_CVM;GRUPO_DFP;MOEDA;ESCALA_MOEDA;ORDEM_EXERC;DT_INI_EXERC;DT_FIM_EXERC;CD_CONTA;DS_CONTA;VL_CONTA;ST_CONTA_FIXA"
    private val balanceHeader = incomeHeader.replace("DT_INI_EXERC;", "")

    private fun income(start: String, end: String, revenue: Int, profit: Int) =
        listOf("3.01;Receita de Venda de Bens e/ou Serviços;$revenue", "3.11;Lucro/Prejuízo Consolidado do Período;$profit", "3.02;Custo;-1")
            .joinToString("") { "11;$end;1;BOA S.A.;1;DF;REAL;MIL;ÚLTIMO;$start;$end;$it.0000000000;S\n" } +
            "99;$end;1;OUTRA S.A.;2;DF;REAL;MIL;ÚLTIMO;$start;$end;3.01;Receita;7.0;S\n"

    /** Equity of 1000 thousand, and 400 thousand of revenue and 100 thousand of profit in 12 months. */
    private fun publish() {
        fun statements(document: String, year: Int, income: String, balance: String = "") {
            val prefix = "${document.lowercase()}_cia_aberta"
            files["$document/DADOS/${prefix}_$year.zip"] = zip(
                "${prefix}_BPP_con_$year.csv" to "$balanceHeader\n$balance", "${prefix}_BPP_ind_$year.csv" to "$balanceHeader\n",
                "${prefix}_DRE_con_$year.csv" to "$incomeHeader\n$income", "${prefix}_DRE_ind_$year.csv" to "$incomeHeader\n",
            )
        }
        listOf(2025, 2026).forEach { year ->
            files["FCA/DADOS/fca_cia_aberta_$year.zip"] = zip(
                "fca_cia_aberta_$year.csv" to "CNPJ\n",
                "fca_cia_aberta_valor_mobiliario_$year.csv" to "CNPJ_Companhia;Codigo_Negociacao\n11;GOOD3\n99;OTHR\n98;\n",
            )
        }
        statements("ITR", 2026, income("2026-01-01", "2026-09-30", 300, 80), "11;2026-09-30;1;BOA S.A.;1;DF;REAL;MIL;ÚLTIMO;2026-09-30;2.03;Patrimônio Líquido Consolidado;1000.0;S\n")
        statements("ITR", 2025, income("2025-01-01", "2025-09-30", 280, 70))
        statements("DFP", 2025, income("2025-01-01", "2025-12-31", 380, 90))
    }

    private fun stock(ticker: String = "GOOD3", revenue: Double = 400e3) = StockFundamentals(
        ticker, 10.0, 0.05, 0.5, 0.1, 0.2, roe = 0.1, roic = 0.1, netDebtToEquity = 0.5, equity = 1000e3,
        marketCap = 2000e3, liquidity = 5e6, priceToSales = 2000e3 / revenue,
    )

    private fun check(vararg stocks: Pair<String, StockFundamentals>) = runBlocking { cvm.check(mapOf(*stocks), today) }

    @Test
    fun comparesAStockWithTheFilesInsideTheZips() {
        publish()
        val results = check("GOOD3.SA" to stock())
        assertNull(results.error)
        val check = results.checks.single()
        assertEquals(emptyList<Any>(), check.warnings + check.notCompared)
        // The 2026 annual file doesn't exist yet, and the parent company's files were not needed.
        assertTrue(requests.any { it.startsWith("DFP/DADOS/dfp_cia_aberta_2026.zip") })
        assertTrue(folder.root.list()!!.none { "_ind_" in it })
    }

    @Test
    fun warnsAndLooksAtTheParentCompanyFirst() {
        publish()
        val warning = check("GOOD3.SA" to stock(revenue = 20e3)).checks.single().warnings.single()
        assertEquals(FilingFigure.REVENUE, warning.figure)
        assertEquals(400e3, warning.filed, 1e-6)
        assertTrue(folder.root.list()!!.any { "_ind_" in it })
    }

    @Test
    fun findsTheCompanyByAnotherShareClass() {
        publish()
        assertEquals(emptyList<FilingFigure>(), check("GOOD4.SA" to stock("GOOD4")).checks.single().notCompared)
        // Registered without its number: found, though it filed nothing here.
        requests.clear()
        check("OTHR3.SA" to stock("OTHR3"))
        assertTrue(folder.root.resolve("itr_cia_aberta_DRE_con_2026.csv.json").readText().contains("\"99\""))
        assertEquals(FilingFigure.entries, check("NONE3.SA" to stock("NONE3")).checks.single().notCompared)
    }

    @Test
    fun downloadsAgainOnlyWhenCvmPublishes() {
        publish()
        check("GOOD3.SA" to stock())
        requests.clear()
        check("GOOD3.SA" to stock())
        assertTrue(requests.toString(), requests.all { " -" in it })
        version = "\"v2\""
        check("GOOD3.SA" to stock())
        assertTrue(requests.any { " -" !in it })
    }

    @Test
    fun aFailureIsReportedNotThrown() {
        failing = true
        val results = check("GOOD3.SA" to stock())
        assertTrue(results.error, results.error!!.contains("HTTP 500"))
        assertTrue(results.checks.isEmpty())
    }
}
