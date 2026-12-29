package com.buddy.budget.portfolio.data

import com.buddy.budget.i18n.tr
import com.buddy.budget.portfolio.model.Provento
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.IOException
import java.math.BigDecimal
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Base64

/**
 * The cash proventos of the last 12 months from the service behind B3's website: free, but unofficial and undocumented,
 * so any answer not laid out as expected is an error. B3 lists a provento only after its data com.
 */
class B3Proventos(
    private val baseUrl: String = "https://sistemaswebb3-listados.b3.com.br/listedCompaniesProxy/CompanyCall",
    private val pauseMillis: Long = 500,
) {

    /** The proventos of every share class of each of [issuers] (PETR, not PETR4), one request at a time. */
    suspend fun fetch(issuers: Collection<String>): Map<String, Result<List<Provento>>> = withContext(Dispatchers.IO) {
        issuers.distinct().withIndex().associate { (index, issuer) ->
            if (index > 0) delay(pauseMillis)
            issuer to try {
                Result.success(parse(issuer, download(issuer)))
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                Result.failure(IllegalStateException(exception.describe(), exception))
            }
        }
    }

    /** Tries again, waiting longer each time, when the connection or B3's server fails. */
    private suspend fun download(issuer: String): String {
        repeat(ATTEMPTS - 1) { attempt ->
            try {
                return request(issuer)
            } catch (exception: IOException) {
                delay(pauseMillis * 2 shl attempt)
            }
        }
        return request(issuer)
    }

    private fun request(issuer: String): String {
        val parameters = """{"issuingCompany":"$issuer","language":"pt-br"}"""
        val token = Base64.getUrlEncoder().encodeToString(parameters.toByteArray())
        val connection = URL("$baseUrl/GetListedSupplementCompany/$token").openConnection() as HttpURLConnection
        connection.setRequestProperty("User-Agent", "Mozilla/5.0")
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        try {
            val status = connection.responseCode
            if (status == 429 || status >= 500) throw IOException("B3: HTTP $status")
            check(status == 200) { "B3: " + tr("unexpected response") + " (HTTP $status)" }
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    internal companion object {
        const val ATTEMPTS = 3
        private val dateFormat = DateTimeFormatter.ofPattern("dd/MM/yyyy")

        /** What B3 answers when a date is not set. */
        private const val NO_DATE = "31/12/9999"

        fun parse(issuer: String, body: String): List<Provento> {
            // B3 answers an unknown code with nothing at all, unlike a company without proventos.
            check(body.isNotBlank()) { "B3: " + tr("no company with the code %s").format(issuer) }
            return try {
                val answer = JsonParser.parseString(body)
                // It may come as JSON inside a string.
                val companies = if (answer.isJsonPrimitive) JsonParser.parseString(answer.asString) else answer
                val company = companies.asJsonArray.single().asJsonObject
                require(company.text("code") == issuer) { "code ${company.text("code")}" }
                requireNotNull(company["cashDividends"]) { "cashDividends" }.asJsonArray.map { provento(it) }
            } catch (exception: RuntimeException) {
                throw IllegalStateException("B3: " + tr("the answer is not laid out as expected") + " (${exception.message})", exception)
            }
        }

        private fun provento(element: JsonElement): Provento {
            val fields = element.asJsonObject
            return Provento(
                isin = fields.text("isinCode").also { require(it.length == 12) { "isinCode $it" } },
                type = fields.text("label").also { require(it.isNotEmpty()) { "label" } },
                grossAmount = BigDecimal(fields.text("rate").replace(".", "").replace(",", ".")).stripTrailingZeros(),
                approvedOn = fields.date("approvedOn"),
                lastDayWithRight = fields.date("lastDatePrior"),
                paidOn = fields.date("paymentDate"),
            )
        }

        private fun JsonObject.text(name: String): String {
            val value = requireNotNull(this[name]) { name }
            return if (value.isJsonNull) "" else value.asString.trim()
        }

        private fun JsonObject.date(name: String): LocalDate? =
            text(name).takeUnless { it.isEmpty() || it == NO_DATE }?.let { LocalDate.parse(it, dateFormat) }
    }
}
