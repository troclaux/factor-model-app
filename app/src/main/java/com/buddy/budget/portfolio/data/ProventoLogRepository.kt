package com.buddy.budget.portfolio.data

import com.buddy.budget.portfolio.model.ProventoLog
import com.google.gson.GsonBuilder
import com.google.gson.TypeAdapter
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonWriter
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime

/** Keeps the last check of the proventos in a [file], to compare the next one with. */
class ProventoLogRepository(private val file: File) {

    private val gson = GsonBuilder()
        .registerTypeAdapter(LocalDate::class.java, asText(LocalDate::parse))
        .registerTypeAdapter(LocalDateTime::class.java, asText(LocalDateTime::parse))
        .create()

    fun load(): ProventoLog = runCatching { gson.fromJson(file.readText(), ProventoLog::class.java) }.getOrNull() ?: ProventoLog()

    /** Written apart and then renamed, so closing the app halfway doesn't lose the earlier check. */
    fun save(log: ProventoLog) {
        val written = File(file.path + ".new")
        written.writeText(gson.toJson(log))
        check(written.renameTo(file)) { "Could not replace ${file.name}" }
    }

    private fun <Value : Any> asText(parse: (String) -> Value) = object : TypeAdapter<Value>() {
        override fun write(writer: JsonWriter, value: Value) {
            writer.value(value.toString())
        }

        override fun read(reader: JsonReader) = parse(reader.nextString())
    }.nullSafe()
}
