package com.gurnoor.orbit.domain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** What a dump offer turns into (CALENDAR_SPEC 5.2). DEADLINE is a task, not an event. */
enum class EventKind { BLOCK, MARKER, DEADLINE }

/** What Orbit wrote, in its own ledger (CALENDAR_SPEC §4). */
enum class OrbitEventKind { BLOCK, MARKER, CONTEST, CLASS }

/** TASK (Orbit 3): a placed block from Shape your day (`task:<id>`); QUICK: the day's Quick ones (`quick:<date>`). */
/** DAY_OFF: the all-day "Midsems" line (`off:<id>`). STUDY: one weekday of an online course (`study:<slot>`). RHYTHM: one session of a weekly rhythm (`rhythm:<session>`). */
enum class EventSource { DUMP, BIG3, CONTEST, TIMETABLE, TASK, QUICK, DAY_OFF, STUDY, RHYTHM }

/** The meaning behind a colour; mapped to a Google colour key by [ColourPicker]. */
enum class ColorKind { FOCUS, EXAM, CONTEST, CLASS, PEOPLE, PERSONAL, DEADLINE }

enum class Confidence { HIGH, MEDIUM, LOW }

/**
 * The seven Google event colours Orbit offers (Flamingo 4, Tangerine 6, Basil 10 and Tomato 11
 * are never offered). [key] is the CalendarContract colour key for Google accounts.
 */
enum class CalColour(val key: String) {
    LAVENDER("1"), SAGE("2"), GRAPE("3"), BANANA("5"), PEACOCK("7"), GRAPHITE("8"), BLUEBERRY("9");

    companion object {
        fun ofKey(key: String?): CalColour? = entries.firstOrNull { it.key == key }
    }
}

/** A Codeforces division, read from the contest name. */
enum class Division { DIV1, DIV2, DIV3, DIV4, EDU }

/** A half-open interval [start, end) in local zoned time. Durations are real elapsed time. */
data class Interval(val start: ZonedDateTime, val end: ZonedDateTime) {
    val minutes: Long get() = Duration.between(start, end).toMinutes()
    fun overlaps(o: Interval): Boolean = start < o.end && o.start < end
    fun contains(o: Interval): Boolean = start <= o.start && o.end <= end
}

/** The result of [DumpParser.parse]. [date] is the DayClock day; [start] is a wall-clock time. */
data class ParsedDump(
    val title: String,
    val kind: EventKind,
    val date: LocalDate,
    val start: LocalTime?,
    val durationMin: Int?,
    val allDay: Boolean,
    val colorKind: ColorKind,
    val confidence: Confidence,
) {
    /** Wall-clock start; times before the day boundary (e.g. 01:00) fall on the next calendar date. */
    fun startDateTime(dayClock: DayClock): LocalDateTime? = start?.let { dayClock.at(date, it) }

    fun interval(dayClock: DayClock, zone: ZoneId): Interval? {
        val s = startDateTime(dayClock) ?: return null
        val begin = s.atZone(zone)
        return Interval(begin, begin.plusMinutes((durationMin ?: 60).toLong()))
    }

    fun toJson(): String = buildJsonObject {
        put("title", JsonPrimitive(title))
        put("kind", JsonPrimitive(kind.name))
        put("date", JsonPrimitive(date.toString()))
        put("start", start?.let { JsonPrimitive(it.toString()) } ?: JsonNull)
        put("durationMin", durationMin?.let { JsonPrimitive(it) } ?: JsonNull)
        put("allDay", JsonPrimitive(allDay))
        put("colorKind", JsonPrimitive(colorKind.name))
        put("confidence", JsonPrimitive(confidence.name))
    }.toString()

    companion object {
        fun fromJson(json: String?): ParsedDump? = json?.let {
            runCatching {
                val o = Json.parseToJsonElement(it).jsonObject
                fun s(k: String) = o[k]?.jsonPrimitive?.contentOrNull
                ParsedDump(
                    title = s("title")!!,
                    kind = EventKind.valueOf(s("kind")!!),
                    date = LocalDate.parse(s("date")!!),
                    start = s("start")?.let(LocalTime::parse),
                    durationMin = o["durationMin"]?.jsonPrimitive?.intOrNull,
                    allDay = o["allDay"]?.jsonPrimitive?.booleanOrNull ?: false,
                    colorKind = ColorKind.valueOf(s("colorKind")!!),
                    confidence = Confidence.valueOf(s("confidence")!!),
                )
            }.getOrNull()
        }
    }
}
