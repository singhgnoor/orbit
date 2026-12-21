package com.gurnoor.orbit.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * Rule-based, on-device reading of a dump for a date or time (CALENDAR_SPEC 5.1,
 * docs/notes/h-dump-parser.md). Returns null when there is neither a date nor a time.
 *
 * Every rule claims a span of the text when it matches; later rules can't reuse claimed
 * characters, so "CS101" never becomes a time and "14 nov" never becomes 14:00.
 */
object DumpParser {

    fun parse(text: String, now: LocalDateTime, dayClock: DayClock, defaultBlockMinutes: Int = 60): ParsedDump? {
        if (text.isBlank()) return null
        val scan = Scan(text)
        val today = dayClock.today(now)

        // 1. Ranges ("2-4", "2 to 4pm", "from 14:00 to 15:30").
        var startTime: LocalTime? = null
        var rangeMinutes: Int? = null
        var timeSpanAt = Int.MAX_VALUE
        scan.first(RANGE) { m -> resolveRange(m) }?.let { (r, at) ->
            startTime = r.first; rangeMinutes = r.second; timeSpanAt = at
        }

        // 2. Durations ("90 min", "1.5h", "an hour").
        var duration: Int? = null
        if (rangeMinutes == null) {
            for ((re, f) in DURATIONS) {
                val d = scan.first(re) { m -> f(m)?.takeIf { it in 5..(24 * 60) } }
                if (d != null) { duration = d.first; break }
            }
        }

        // 3. Explicit clock times (am/pm, h:mm, noon, midnight) — before dates.
        var meridiemExplicit = false
        var hourBare: Int? = null
        var minuteBare = 0
        var leadingZero = false
        if (startTime == null) {
            scan.first(TIME_AMPM) { m ->
                val h = m.groupValues[1].toInt(); val mm = m.groupValues[2].ifEmpty { "0" }.toInt()
                if (h !in 1..12 || mm > 59) null else {
                    val pm = m.groupValues[3].lowercase().startsWith("p")
                    LocalTime.of((h % 12) + if (pm) 12 else 0, mm)
                }
            }?.let { (t, at) -> startTime = t; meridiemExplicit = true; timeSpanAt = at }
        }
        if (startTime == null) {
            scan.first(TIME_NOON) { m -> if (m.groupValues[1].lowercase() == "midnight") LocalTime.MIDNIGHT else LocalTime.NOON }
                ?.let { (t, at) -> startTime = t; meridiemExplicit = true; timeSpanAt = at }
        }
        if (startTime == null) {
            scan.first(TIME_AT_HHMM) { m -> hhmm(m.groupValues[1]) }
                ?.let { (t, at) -> startTime = t; meridiemExplicit = true; timeSpanAt = at }
        }
        if (startTime == null) {
            scan.first(TIME_COLON) { m ->
                val raw = m.groupValues[1]; val h = raw.toInt(); val mm = m.groupValues[2].toInt()
                if (h > 23 || mm > 59) null else Triple(h, mm, raw.length == 2 && raw.startsWith("0"))
            }?.let { (v, at) -> hourBare = v.first; minuteBare = v.second; leadingZero = v.third; timeSpanAt = at }
        }

        // 4. Dates.
        var date: LocalDate? = null
        var tonight = false
        var dateSpanAt = Int.MAX_VALUE
        scan.first(DAY_AFTER) { today.plusDays(2) }?.let { (d, at) -> date = d; dateSpanAt = at }
        if (date == null) scan.first(TOMORROW) { today.plusDays(1) }?.let { (d, at) -> date = d; dateSpanAt = at }
        if (date == null) scan.first(TODAY) { m -> m.groupValues[1].lowercase() }?.let { (w, at) ->
            date = today; tonight = w == "tonight"; dateSpanAt = at
        }
        if (date == null) scan.first(WEEKDAY) { m ->
            val dow = weekday(m.groupValues[2]) ?: return@first null
            val ahead = ((dow.value - today.dayOfWeek.value) + 7) % 7
            val base = today.plusDays(ahead.toLong())
            if (m.groupValues[1].lowercase() == "next") base.plusDays(7) else base
        }?.let { (d, at) -> date = d; dateSpanAt = at }
        if (date == null) scan.first(DAY_MONTH) { m -> dayMonth(m.groupValues[1].toInt(), month(m.groupValues[2]), null, today) }
            ?.let { (d, at) -> date = d; dateSpanAt = at }
        if (date == null) scan.first(MONTH_DAY) { m -> dayMonth(m.groupValues[2].toInt(), month(m.groupValues[1]), null, today) }
            ?.let { (d, at) -> date = d; dateSpanAt = at }
        if (date == null) scan.first(SLASH_DATE) { m ->
            dayMonth(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].ifEmpty { null }?.toInt(), today)
        }?.let { (d, at) -> date = d; dateSpanAt = at }

        // 5. Bare "at H" (after dates, so "at 14 nov" stays a date).
        if (startTime == null && hourBare == null) {
            scan.first(TIME_AT_BARE) { m -> m.groupValues[1].toInt().takeIf { it in 0..23 }?.let { it to m.groupValues[1] } }
                ?.let { (v, at) -> hourBare = v.first; leadingZero = v.second.length == 2 && v.second.startsWith("0"); timeSpanAt = at }
        }
        if (startTime == null && hourBare == null) {
            scan.first(TIME_HHMM_STANDALONE) { m -> m.groupValues[1].toInt().takeIf { it !in 1900..2099 }?.let { hhmm(m.groupValues[1]) } }
                ?.let { (t, at) -> startTime = t; meridiemExplicit = true; timeSpanAt = at }
        }

        // 6. Part-of-day words: a time on their own, or a meridiem hint for a bare hour.
        var hint: Boolean? = null // true = PM
        var partTime: LocalTime? = null
        scan.first(PART_OF_DAY) { m -> m.groupValues[2].lowercase() }?.let { (w, at) ->
            when (w) {
                "morning" -> { hint = false; partTime = LocalTime.of(9, 0) }
                "afternoon" -> { hint = true; partTime = LocalTime.of(14, 0) }
                "evening" -> { hint = true; partTime = LocalTime.of(18, 0) }
                else -> { hint = true; partTime = LocalTime.of(21, 0) }
            }
            if (startTime == null && hourBare == null) timeSpanAt = minOf(timeSpanAt, at)
        }

        if (startTime == null && hourBare != null) {
            startTime = resolveBare(hourBare!!, minuteBare, leadingZero, tonight, hint)
        }
        if (startTime == null && meridiemExplicit.not()) {
            startTime = partTime ?: if (tonight) LocalTime.of(21, 0) else null
        }

        if (date == null && startTime == null) return null
        val explicitDate = date != null
        val explicitTime = startTime != null
        val day = date ?: today

        // Kind words.
        val firstSpan = minOf(dateSpanAt, timeSpanAt)
        val deadline = DEADLINE_WORDS.findAll(text).any { it.range.first < firstSpan }
        val marker = MARKER_WORDS.containsMatchIn(text)
        val block = BLOCK_WORDS.containsMatchIn(text)
        val kind = when {
            deadline -> EventKind.DEADLINE
            marker -> EventKind.MARKER
            block -> EventKind.BLOCK
            startTime != null || duration != null -> EventKind.BLOCK
            else -> EventKind.MARKER
        }
        val allDay = kind == EventKind.MARKER && startTime == null
        val durationMin = when {
            kind == EventKind.DEADLINE || allDay -> null
            rangeMinutes != null -> rangeMinutes
            duration != null -> duration
            kind == EventKind.BLOCK -> defaultBlockMinutes
            else -> 60
        }
        val confidence = when {
            explicitDate && explicitTime -> Confidence.HIGH
            !marker && !block && !deadline && !explicitTime -> Confidence.LOW
            else -> Confidence.MEDIUM
        }
        return ParsedDump(
            title = scan.title(),
            kind = kind,
            date = day,
            start = startTime,
            durationMin = durationMin,
            allDay = allDay,
            colorKind = colorKind(text, kind),
            confidence = confidence,
        )
    }

    /** The word that set the kind, for the preview card's neutral tag ("Quiz", "Deep work"). */
    /**
     * Orbit 3 (TaskSizer): the first explicit duration in [text] using the same rules as [parse]
     * ("90 min", "1.5h", "an hour", "2h 30m"), or null. Clock ranges don't count here.
     */
    fun durationMinutes(text: String): Int? {
        val t = text.lowercase()
        var best: Pair<Int, Int>? = null // (position, minutes)
        for ((re, f) in DURATIONS) {
            for (m in re.findAll(t)) {
                val v = f(m)?.takeIf { it in 1..(24 * 60) } ?: continue
                if (best == null || m.range.first < best.first) best = m.range.first to v
                break
            }
        }
        return best?.second
    }

    fun kindWord(text: String): String? =
        (MARKER_WORDS.find(text) ?: BLOCK_WORDS.find(text))
            ?.value?.lowercase()?.replace(Regex("\\s+"), " ")?.replaceFirstChar { it.uppercaseChar() }

    fun colorKind(text: String, kind: EventKind): ColorKind = when {
        kind == EventKind.DEADLINE -> ColorKind.DEADLINE
        FOCUS_WORDS.containsMatchIn(text) -> ColorKind.FOCUS
        EXAM_WORDS.containsMatchIn(text) -> ColorKind.EXAM
        CONTEST_WORDS.containsMatchIn(text) -> ColorKind.CONTEST
        CLASS_WORDS.containsMatchIn(text) -> ColorKind.CLASS
        PEOPLE_WORDS.containsMatchIn(text) -> ColorKind.PEOPLE
        else -> ColorKind.PERSONAL
    }

    // ---------- resolution helpers ----------

    /** A bare 1–7 → PM, 8–11 → AM, 12 → noon; a leading zero or ≥ 13 is 24h. "tonight" 1–3 → after midnight. */
    private fun resolveBare(h: Int, m: Int, leadingZero: Boolean, tonight: Boolean, pmHint: Boolean?): LocalTime? {
        if (m > 59 || h > 23) return null
        if (leadingZero || h >= 13 || h == 0) return LocalTime.of(h, m)
        if (tonight) return when (h) {
            in 1..3 -> LocalTime.of(h, m)
            12 -> LocalTime.of(0, m)
            else -> LocalTime.of(h + 12, m)
        }
        return when (pmHint) {
            true -> LocalTime.of(if (h == 12) 12 else h + 12, m)
            false -> LocalTime.of(if (h == 12) 0 else h, m)
            null -> when (h) {
                in 1..7 -> LocalTime.of(h + 12, m)
                12 -> LocalTime.of(12, m)
                else -> LocalTime.of(h, m)
            }
        }
    }

    private fun resolveRange(m: MatchResult): Pair<LocalTime, Int>? {
        val g = m.groupValues
        val sh = g[1].toInt(); val sm = g[2].ifEmpty { "0" }.toInt(); val sap = g[3].lowercase()
        val eh = g[4].toInt(); val em = g[5].ifEmpty { "0" }.toInt(); val eap = g[6].lowercase()
        if (sm > 59 || em > 59 || sh > 23 || eh > 23) return null
        fun withAp(h: Int, ap: String) = if (h !in 1..12) null else (h % 12) + if (ap.startsWith("p")) 12 else 0
        val endMin: Int
        var startMin: Int
        when {
            eap.isNotEmpty() -> {
                endMin = (withAp(eh, eap) ?: return null) * 60 + em
                startMin = if (sap.isNotEmpty()) (withAp(sh, sap) ?: return null) * 60 + sm
                else ((withAp(sh, eap) ?: return null) * 60 + sm).let { if (it >= endMin) it - 12 * 60 else it }
                if (startMin < 0) startMin += 12 * 60
            }
            else -> {
                startMin = if (sap.isNotEmpty()) (withAp(sh, sap) ?: return null) * 60 + sm
                else (resolveBare(sh, sm, g[1].length == 2 && g[1].startsWith("0"), false, null) ?: return null).toSecondOfDay() / 60
                var e = if (eh >= 13 || (g[4].length == 2 && g[4].startsWith("0"))) eh * 60 + em
                else (eh % 12) * 60 + em + if (startMin >= 12 * 60) 12 * 60 else 0
                while (e <= startMin) e += 12 * 60
                endMin = e
            }
        }
        val len = endMin - startMin
        if (len <= 0 || len > 12 * 60) return null
        return LocalTime.of(startMin / 60 % 24, startMin % 60) to len
    }

    private fun hhmm(s: String): LocalTime? {
        val h = s.substring(0, 2).toInt(); val m = s.substring(2, 4).toInt()
        return if (h > 23 || m > 59) null else LocalTime.of(h, m)
    }

    private fun dayMonth(d: Int, month: Int?, year: Int?, today: LocalDate): LocalDate? {
        if (month == null || month !in 1..12 || d !in 1..31) return null
        val y = when {
            year == null -> today.year
            year < 100 -> 2000 + year
            else -> year
        }
        val date = runCatching { LocalDate.of(y, month, d) }.getOrNull() ?: return null
        return if (year == null && date < today) runCatching { LocalDate.of(y + 1, month, d) }.getOrNull() else date
    }

    private fun weekday(w: String): DayOfWeek? = when (w.lowercase().take(3)) {
        "mon" -> DayOfWeek.MONDAY; "tue" -> DayOfWeek.TUESDAY; "wed" -> DayOfWeek.WEDNESDAY
        "thu" -> DayOfWeek.THURSDAY; "fri" -> DayOfWeek.FRIDAY; "sat" -> DayOfWeek.SATURDAY
        "sun" -> DayOfWeek.SUNDAY; else -> null
    }

    private fun month(w: String): Int? = MONTHS.indexOfFirst { w.lowercase().startsWith(it) }.takeIf { it >= 0 }?.plus(1)

    // ---------- the span scanner ----------

    private class Scan(val text: String) {
        private val claimed = BooleanArray(text.length)

        fun isClaimed(r: IntRange) = r.any { claimed[it] }

        /** First match whose span is free and which [accept] turns into a value; claims it. Returns value + span start. */
        fun <T : Any> first(re: Regex, accept: (MatchResult) -> T?): Pair<T, Int>? {
            var m = re.find(text)
            while (m != null) {
                if (!isClaimed(m.range)) {
                    val v = accept(m)
                    if (v != null) {
                        claim(m.range)
                        return v to m.range.first
                    }
                }
                m = if (m.range.first + 1 <= text.length) re.find(text, m.range.first + 1) else null
            }
            return null
        }

        private fun claim(r: IntRange) {
            var start = r.first
            // Swallow one filler word just before the span ("at", "on", "for", "from", "by", "this", "next").
            val before = text.substring(0, start)
            FILLER_BEFORE.find(before)?.let { f -> start = f.range.first }
            for (i in start..r.last) claimed[i] = true
        }

        fun title(): String {
            val sb = StringBuilder()
            for (i in text.indices) sb.append(if (claimed[i]) ' ' else text[i])
            var t = sb.toString().replace(Regex("\\s+"), " ").trim()
            t = t.replace(Regex("(?i)\\b(at|on|for|from|this|next)\\s*$"), "").trim()
            t = t.trim(',', '.', ';', ':', '-', '–', '—', ' ')
            t = t.replace(Regex("\\s+([,.;:])"), "$1").replace(Regex("\\s+"), " ").trim()
            if (t.isEmpty()) t = text.trim()
            return t.replaceFirstChar { it.uppercaseChar() }
        }
    }

    // ---------- patterns ----------

    private const val I = "(?i)"
    private const val AP = "(a\\.?m\\.?|p\\.?m\\.?)"
    private const val MONTH_ALT = "january|jan|february|feb|march|mar|april|apr|may|june|jun|july|jul|august|aug|september|sept|sep|october|oct|november|nov|december|dec"
    private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

    private val RANGE = Regex(
        "$I\\b(?:from\\s+)?(\\d{1,2})(?::(\\d{2}))?\\s*(?:$AP)?\\s*(?:-|–|—|\\bto\\b|\\btill\\b|\\buntil\\b)\\s*(\\d{1,2})(?::(\\d{2}))?\\s*(?:$AP)?(?!\\s*(?:h|hr|hrs|hours?|m|mins?|minutes?)\\b)(?![\\d/:])",
    )
    private val DURATIONS: List<Pair<Regex, (MatchResult) -> Int?>> = listOf(
        Regex("$I\\b(\\d{1,2})\\s*h(?:rs?|ours?)?\\s*(\\d{1,2})\\s*m(?:ins?|inutes?)?\\b") to { m -> m.groupValues[1].toInt() * 60 + m.groupValues[2].toInt() },
        Regex("$I\\b(?:an?|one)\\s+hour\\s+and\\s+a\\s+half\\b") to { _ -> 90 },
        Regex("$I\\bhalf\\s+an?\\s+hour\\b") to { _ -> 30 },
        Regex("$I\\b(?:an|one)\\s+hour\\b") to { _ -> 60 },
        Regex("$I\\b(\\d+(?:\\.\\d+)?)\\s*(?:h|hr|hrs|hours?)\\b") to { m -> m.groupValues[1].toDoubleOrNull()?.let { (it * 60).toInt() } },
        Regex("$I\\b(\\d{1,3})\\s*(?:m|mins?|minutes?)\\b") to { m -> m.groupValues[1].toInt() },
    )
    private val TIME_AMPM = Regex("$I\\b(?:at\\s+|@\\s*)?(\\d{1,2})(?::(\\d{2}))?\\s*$AP(?![a-z])")
    private val TIME_NOON = Regex("$I\\b(?:at\\s+)?(noon|midday|midnight)\\b")
    private val TIME_AT_HHMM = Regex("$I(?:\\bat\\s+|@\\s*)(\\d{4})\\b")
    private val TIME_COLON = Regex("$I\\b(?:at\\s+|@\\s*)?(\\d{1,2}):(\\d{2})\\b")
    private val TIME_AT_BARE = Regex("$I(?:\\bat\\s+|@\\s*)(\\d{1,2})\\b(?![:/]\\d)(?!\\s*(?:$MONTH_ALT)\\b)")
    private val TIME_HHMM_STANDALONE = Regex("(?<![\\w/:.])(\\d{4})(?![\\w/:.])")
    private val DAY_AFTER = Regex("$I\\bday\\s+after\\s+(?:tomorrow|tmrw|tmr)\\b")
    private val TOMORROW = Regex("$I\\b(?:tomorrow|tmrw|tmr|tomorow|2moro)\\b")
    private val TODAY = Regex("$I\\b(today|tonight)\\b")
    private val WEEKDAY = Regex("$I\\b(?:(this|next|coming)\\s+)?(monday|mon|tuesday|tues|tue|wednesday|wed|thursday|thurs|thur|thu|friday|fri|saturday|sat|sunday|sun)\\b")
    private val DAY_MONTH = Regex("$I\\b(\\d{1,2})(?:st|nd|rd|th)?\\s+(?:of\\s+)?($MONTH_ALT)\\b")
    private val MONTH_DAY = Regex("$I\\b($MONTH_ALT)\\s+(\\d{1,2})(?:st|nd|rd|th)?\\b")
    private val SLASH_DATE = Regex("$I\\b(\\d{1,2})/(\\d{1,2})(?:/(\\d{2}|\\d{4}))?\\b")
    private val PART_OF_DAY = Regex("$I\\b(this\\s+|in\\s+the\\s+)?(morning|afternoon|evening|night)\\b")
    private val FILLER_BEFORE = Regex("$I\\b(?:at|on|for|from|by|this|next|in)\\s+$")

    private val DEADLINE_WORDS = Regex("$I\\b(by|due|submit|submission|deadline|before)\\b")
    private val MARKER_WORDS = Regex("$I\\b(quiz(?:zes)?|tests?|exams?|midsems?|endsems?|viva|presentation|class(?:es)?|lectures?|labs?|contests?|round|interview)\\b")
    private val BLOCK_WORDS = Regex("$I\\b(deep\\s+work|focus|study|work\\s+on|practice|practise|gym|call|meet|meeting)\\b")
    private val FOCUS_WORDS = Regex("$I\\b(deep\\s+work|focus|study)\\b")
    private val EXAM_WORDS = Regex("$I\\b(quiz(?:zes)?|tests?|exams?|midsems?|endsems?|viva)\\b")
    private val CONTEST_WORDS = Regex("$I\\b(contests?|round|codeforces)\\b")
    private val CLASS_WORDS = Regex("$I\\b(class(?:es)?|lectures?|labs?)\\b")
    /** A meeting, or a call with someone ("call mom"). "call home" reads as personal (spec board). */
    private val PEOPLE_WORDS = Regex("$I\\b(?:meet|meeting)\\b|\\bcall\\s+(?:with\\s+)?(?!home\\b|back\\b)[a-z]")
}
