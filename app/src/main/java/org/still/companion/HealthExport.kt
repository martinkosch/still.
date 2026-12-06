// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

const val EXPORT_SCHEMA_VERSION = 4
const val MAX_EXPORT_DAYS = 31L

enum class ExportFormat(val extension: String, val label: String) { CSV("csv", "CSV"), JSON("json", "JSON") }

/** A bounded interval of local dates, inclusive. Does not select or identify a watch. */
data class ExportSelection(val first: LocalDate, val last: LocalDate, val zone: ZoneId) {
    val days = ChronoUnit.DAYS.between(first, last) + 1
    init {
        require(days in 1..MAX_EXPORT_DAYS)
        // Existing activity/sleep providers use signed epoch seconds. Leave room for the previous second.
        require(dayRange(first, zone).from / 1000L > Int.MIN_VALUE.toLong())
        require((dayRange(last, zone).until - 1) / 1000L <= Int.MAX_VALUE.toLong())
    }
    fun dates() = (0 until days).map(first::plusDays)
    fun filename(format: ExportFormat) = "still-daily-$first-to-$last.${format.extension}"
}

fun parseExportSelection(first: String, last: String, zone: ZoneId, today: LocalDate): ExportSelection? = try {
    val from = LocalDate.parse(first.trim())
    val to = LocalDate.parse(last.trim())
    if (from < LocalDate.of(1970, 1, 2) || to > today) null else ExportSelection(from, to, zone)
} catch (_: RuntimeException) { null }

/** Only allowlisted domain data, not device IDs, aliases, raw preferences, notifications or keys. */
data class HealthExport(val model: String, val selection: ExportSelection, val createdAt: Instant, val days: List<Daily>) {
    init {
        require(model.matches(Regex("[A-Z0-9_]+")))
        require(days.map { it.day } == selection.dates())
        require(days.all { it.range == dayRange(it.day, selection.zone) })
    }
    private data class Row(val day: Daily, val metric: Metric, val reading: Reading)
    private val rows = days.flatMap { day ->
        Metric.entries.filterNot { it == Metric.PHONE_STEPS }.map { metric ->
            Row(day, metric, day.readings[metric] ?: Reading(Availability.UNVERIFIED))
        }
    }
    val rowCount get() = rows.size
    val recordedCount get() = rows.count { it.reading.availability == Availability.AVAILABLE }
    val errorCount get() = rows.count { it.reading.availability == Availability.ERROR }

    /** CSV and JSON are equivalent row sets. Times are UTC ISO-8601, and local dates have an explicit zone. */
    fun serialize(format: ExportFormat): String = when (format) { ExportFormat.CSV -> csv(); ExportFormat.JSON -> json() }
    private fun iso(at: Long?) = at?.let { Instant.ofEpochMilli(it).toString() }
    private fun csv(): String = buildString {
        append("schema_version,exported_at_utc,device_model_code,time_zone,local_date,day_start_utc,day_end_utc_exclusive,metric,value,unit,availability,recorded_at_utc,source\r\n")
        rows.forEach { (day, metric, reading) ->
            // No arbitrary device aliases or free-form notes are exported. Quoting also handles commas/newlines.
            append(listOf(EXPORT_SCHEMA_VERSION.toString(), createdAt.toString(), model, selection.zone.id,
                day.day.toString(), iso(day.range.from), iso(day.range.until), metric.name,
                reading.value?.toString(), metric.unit, reading.availability.name, iso(reading.at), reading.source)
                .joinToString(",") { csvCell(it) })
            append("\r\n")
        }
    }
    private fun json(): String = buildString {
        append("{\n  \"schema_version\": $EXPORT_SCHEMA_VERSION,\n  \"kind\": \"daily_summaries\",\n")
        append("  \"exported_at_utc\": ${jsonString(createdAt.toString())},\n  \"device_model_code\": ${jsonString(model)},\n")
        append("  \"time_zone\": ${jsonString(selection.zone.id)},\n  \"first_local_date\": ${jsonString(selection.first.toString())},\n  \"last_local_date\": ${jsonString(selection.last.toString())},\n  \"rows\": [\n")
        rows.forEachIndexed { index, (day, metric, reading) ->
            if (index > 0) append(",\n")
            append("    {\"local_date\": ${jsonString(day.day.toString())}, \"day_start_utc\": ${jsonString(iso(day.range.from))}, \"day_end_utc_exclusive\": ${jsonString(iso(day.range.until))}, ")
            append("\"metric\": ${jsonString(metric.name)}, \"value\": ${reading.value ?: "null"}, \"unit\": ${jsonString(metric.unit)}, \"availability\": ${jsonString(reading.availability.name)}, ")
            append("\"recorded_at_utc\": ${jsonString(iso(reading.at))}, \"source\": ${jsonString(reading.source)}}")
        }
        append("\n  ]\n}\n")
    }
}

/** RFC 4180 quoting. Current source labels are internal constants, but also guard spreadsheet formula prefixes. */
internal fun csvCell(value: String?): String {
    if (value == null) return ""
    // Numeric readings are generated from finite Doubles. A genuine signed number is not a formula.
    val dangerous = value.trimStart().firstOrNull() in listOf('=', '+', '-', '@') || value.firstOrNull() in listOf('\t', '\r', '\n')
    val safe = if (dangerous && value.toDoubleOrNull()?.isFinite() != true) "'$value" else value
    return "\"${safe.replace("\"", "\"\"")}\""
}

internal fun jsonString(value: String?): String {
    if (value == null) return "null"
    return buildString {
        append('"')
        value.forEach { ch -> when (ch) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\b' -> append("\\b")
            '\u000c' -> append("\\f")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else -> if (ch.code < 32 || ch.isSurrogate()) append("\\u${ch.code.toString(16).padStart(4, '0')}") else append(ch)
        } }
        append('"')
    }
}
