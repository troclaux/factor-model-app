package com.buddy.budget.portfolio.data

import com.buddy.budget.portfolio.model.Provento
import com.buddy.budget.portfolio.model.ProventoLog
import com.buddy.budget.portfolio.model.ProventoWarning
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.math.BigDecimal
import java.net.InetAddress
import java.net.ServerSocket
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Base64
import java.util.Collections
import kotlin.concurrent.thread

class B3ProventosTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val server = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
    /** The status and body of each answer, in order; the last one repeats. */
    private val answers = mutableListOf<Pair<Int, String>>()
    private val requests = Collections.synchronizedList(mutableListOf<String>())
    private val serving = thread {
        while (!server.isClosed) runCatching { server.accept() }.onSuccess { socket ->
            socket.use {
                val lines = generateSequence(it.getInputStream().bufferedReader()::readLine).takeWhile(String::isNotEmpty).toList()
                requests += String(Base64.getUrlDecoder().decode(lines.first().split(" ")[1].substringAfterLast("/")))
                val (status, body) = answers[minOf(requests.size, answers.size) - 1]
                val bytes = body.toByteArray()
                it.getOutputStream().write("HTTP/1.1 $status X\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray() + bytes)
            }
        }
    }
    private val b3 = B3Proventos("http://127.0.0.1:${server.localPort}", pauseMillis = 1)

    @After
    fun stop() {
        server.close()
        serving.join()
    }

    private fun fetch(vararg issuers: String) = runBlocking { b3.fetch(issuers.toList()) }

    /** One of B3's own records, from December 2026. */
    private val record = """{"assetIssued":"BRPETRACNPR6","paymentDate":"22/02/2027","rate":"0,59366387000","relatedTo":"Anual/2026",
        "approvedOn":"02/12/2026","isinCode":"BRPETRACNPR6","label":"JRS CAP PROPRIO","lastDatePrior":"21/12/2026","remarks":""}"""

    private fun answer(vararg records: String, code: String = "PETR") = """[{"code":"$code","cashDividends":[${records.joinToString()}]}]"""

    private val petr4 = Provento(
        "BRPETRACNPR6", "JRS CAP PROPRIO", BigDecimal("0.59366387"), LocalDate.of(2026, 12, 2), LocalDate.of(2026, 12, 21), LocalDate.of(2027, 2, 22),
    )

    @Test
    fun readsBrazilianNumbersAndDates() {
        answers += 200 to answer(record)
        assertEquals(listOf(petr4), fetch("PETR").getValue("PETR").getOrThrow())
        assertEquals("""{"issuingCompany":"PETR","language":"pt-br"}""", requests.single())
        assertEquals(BigDecimal("1234.5"), B3Proventos.parse("PETR", answer(record.replace("0,59366387000", "1.234,50"))).single().grossAmount)
    }

    @Test
    fun datesNotSetAreNull() {
        listOf("31/12/9999", "").forEach { unset ->
            assertEquals(listOf(petr4.copy(paidOn = null)), B3Proventos.parse("PETR", answer(record.replace("22/02/2027", unset))))
        }
    }

    @Test
    fun readsJsonInsideAString() {
        val quoted = com.google.gson.JsonPrimitive(answer(record)).toString()
        assertEquals(listOf(petr4), B3Proventos.parse("PETR", quoted))
    }

    @Test
    fun aCompanyWithoutProventosIsNotAnError() {
        assertEquals(emptyList<Provento>(), B3Proventos.parse("PETR", answer()))
    }

    @Test
    fun anythingUnexpectedIsAnError() {
        listOf(
            "", "[]", "<html>blocked</html>", """[{"code":"PETR"}]""", answer(record, code = "VALE"),
            answer(record.replace("lastDatePrior", "dataCom")), answer(record.replace("21/12/2026", "2026-12-21")), answer(record.replace("0,59366387000", "")),
        ).forEach { body -> assertThrows(body, IllegalStateException::class.java) { B3Proventos.parse("PETR", body) } }
    }

    @Test
    fun retriesWhenTheServerFailsAndKeepsOtherCompanies() {
        answers += listOf(503 to "", 503 to "", 200 to answer(record), 403 to "")
        val results = fetch("PETR", "VALE", "PETR")
        assertEquals(listOf(petr4), results.getValue("PETR").getOrThrow())
        assertTrue(results.getValue("VALE").exceptionOrNull()!!.message!!.contains("HTTP 403"))
        assertEquals(4, requests.size)
    }

    @Test
    fun givesUpAfterThreeAttempts() {
        answers += 500 to ""
        assertTrue(fetch("PETR").getValue("PETR").exceptionOrNull()!!.message!!.contains("HTTP 500"))
        assertEquals(3, requests.size)
    }

    @Test
    fun theLogSurvivesClosingTheApp() {
        val repository = ProventoLogRepository(File(folder.root, "proventos.json"))
        assertEquals(ProventoLog(), repository.load())
        val undated = petr4.copy(paidOn = null)
        val log = ProventoLog(LocalDateTime.of(2026, 12, 29, 9, 0), mapOf("PETR" to listOf(petr4)), listOf(ProventoWarning("PETR4", petr4, undated)), mapOf("VALE" to "HTTP 500"))
        repository.save(log)
        repository.save(log)
        assertEquals(log, repository.load())
    }
}
