package com.gurnoor.orbit.ui.phone

import android.content.pm.ApplicationInfo
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.data.effectiveSize
import com.gurnoor.orbit.domain.Mood
import com.gurnoor.orbit.domain.PatternFinder
import com.gurnoor.orbit.domain.TaskSize
import com.gurnoor.orbit.domain.TaskStatus
import com.gurnoor.orbit.wellbeing.AppKind
import com.gurnoor.orbit.wellbeing.SessionBuilder
import com.gurnoor.orbit.wellbeing.UsageAppEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

enum class PhoneMode { DAY, WEEK, MONTH }

/** A piece of the day strip, as fractions of 04:00 → 04:00. */
data class StripPiece(val from: Float, val to: Float, val kind: AppKind)

data class AppRow(val appId: Long, val pkg: String, val label: String, val ms: Long, val opens: Int, val kind: AppKind, val chattingMs: Long, val checkIn: Boolean)

data class DayBar(val date: LocalDate, val covered: Boolean, val helpsMs: Long = 0, val neutralMs: Long = 0, val driftMs: Long = 0) {
    val totalMs: Long get() = helpsMs + neutralMs + driftMs
}

data class Facts(val unlocks: Int, val longestMin: Int, val firstLook: String?, val lastUse: String?, val afterBedMin: Int, val checkIns: Int, val chatting: Int)

data class LabelSuggestion(val app: UsageAppEntity, val ms: Long, val suggested: AppKind)

data class AppDetail(
    val app: AppRow,
    val days: List<Pair<LocalDate, Long>>,
    /** 24 hourly buckets over 4 weeks, ms. */
    val hours: List<Long>,
    /** Longest stretches: (start, minutes). */
    val longest: List<Pair<Instant, Int>>,
)

data class PhoneUi(
    val loaded: Boolean = false,
    val access: Boolean = true,
    val mode: PhoneMode = PhoneMode.DAY,
    val date: LocalDate = LocalDate.now(),
    val isToday: Boolean = true,
    /** Day (or average per covered day for week/month). Null = no data for the period (honest gap). */
    val screenMs: Long? = null,
    val helpsMs: Long = 0,
    val neutralMs: Long = 0,
    val driftMs: Long = 0,
    /** Minutes against the usual same weekday (needs ≥ 3 earlier ones). Negative = less. */
    val usualDelta: Int? = null,
    val coveredFraction: Float = 0f,
    val strip: List<StripPiece> = emptyList(),
    val blocks: List<Pair<Float, Float>> = emptyList(),
    val apps: List<AppRow> = emptyList(),
    val otherMs: Long = 0,
    val otherCount: Int = 0,
    val facts: Facts? = null,
    val bars: List<DayBar> = emptyList(),
    val pattern: PatternFinder.Result? = null,
    val review: List<LabelSuggestion>? = null,
    val coveredDays: Int = 0,
)

/**
 * P1 · Phone (ORBIT_3_SPEC §8.6). Everything here is read from wellbeing.db on this phone and stays
 * here. No goals, no limits, no scores; "drift", never "wasted"; unknown is never shown as zero.
 */
class PhoneViewModel(private val c: AppContainer) : ViewModel() {
    private val w = c.wellbeing
    private val _ui = MutableStateFlow(PhoneUi(date = c.clock.today()))
    val ui: StateFlow<PhoneUi> = _ui

    private val _detail = MutableStateFlow<AppDetail?>(null)
    val detail: StateFlow<AppDetail?> = _detail

    private var loading: kotlinx.coroutines.Job? = null

    fun setMode(m: PhoneMode) { _ui.value = _ui.value.copy(mode = m); refresh() }

    fun shiftDate(days: Long) {
        val d = _ui.value.date.plusDays(days)
        if (d.isAfter(c.clock.today())) return
        _ui.value = _ui.value.copy(date = d); refresh()
    }

    /** Shows what is stored straight away; with [collect] it then copies new events and shows the result. */
    fun refresh(collect: Boolean = false) {
        loading?.cancel()
        loading = viewModelScope.launch {
            if (!w.hasAccess()) { _ui.value = _ui.value.copy(loaded = true, access = false); return@launch }
            withContext(Dispatchers.IO) {
                // First visit of the day has nothing for today yet: wait for it rather than flash "no data".
                val today = c.clock.today().toEpochDay()
                if (!collect || w.dao.days(today, today).isNotEmpty()) show()
                if (collect) {
                    w.collect()
                    w.refreshLabels()
                    val now = System.currentTimeMillis()
                    // Yesterday too: a bedtime confirmed since then changes its "after bed" minutes.
                    w.rebuild(now - 2 * 86_400_000L, now)
                    if (w.dao.days(0, Long.MAX_VALUE).size < 3) w.rebuildAll()
                    show()
                }
            }
        }
    }

    private suspend fun show() {
        val next = build(_ui.value.mode, _ui.value.date).copy(review = if (c.settings.current().phoneLabelsReviewed) null else suggestions())
        currentCoroutineContext().ensureActive()
        _ui.value = next
    }

    private suspend fun build(mode: PhoneMode, date: LocalDate): PhoneUi {
        val today = c.clock.today()
        val apps = w.dao.apps().associateBy { it.id }
        val (from, to) = when (mode) {
            PhoneMode.DAY -> date to date
            PhoneMode.WEEK -> date.minusDays(6) to date
            PhoneMode.MONTH -> date.minusDays(29) to date
        }
        val days = w.dao.days(from.toEpochDay(), to.toEpochDay()).associateBy { it.date }
        val fullDay = 20 * 3_600_000L
        val bars = generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(to) }.map { d ->
            val row = days[d.toEpochDay()]
            val partOk = d == today && row != null && row.coveredMs > 0
            if (row == null || (row.coveredMs < fullDay && !partOk)) DayBar(d, false)
            else DayBar(d, true, row.helpsMs, (row.screenMs - row.helpsMs - row.driftMs).coerceAtLeast(0), row.driftMs)
        }.toList()
        val covered = bars.filter { it.covered }
        val n = covered.size.coerceAtLeast(1)
        val screen = if (covered.isEmpty()) null else covered.sumOf { it.totalMs } / n
        val appDays = w.dao.appDays(from.toEpochDay(), to.toEpochDay())
        val byApp = appDays.groupBy { it.appId }.map { (id, list) -> Triple(id, list.sumOf { it.ms }, list.sumOf { it.opens }) }.sortedByDescending { it.second }
        val (start, end) = w.bounds(from).first to w.bounds(to).second
        val chatting = w.dao.checkInsSince(start).filter { it.reply == "CHATTING" && it.sessionStart < end }
        val pieces = w.pieces(start, end)
        val chattingMs = chatting.associate { ci -> ci.appId to 0L }.toMutableMap()
        chatting.forEach { ci -> chattingMs[ci.appId] = (chattingMs[ci.appId] ?: 0L) + pieces.filter { it.appId == ci.appId && it.stretchStart == ci.sessionStart }.sumOf { it.end - it.start } }
        val rows = byApp.mapNotNull { (id, ms, opens) ->
            val a = apps[id] ?: return@mapNotNull null
            AppRow(id, a.packageName, a.label, ms, opens, kindOf(a), chattingMs[id] ?: 0L, a.checkIn)
        }
        val top = rows.take(5)
        val rest = rows.drop(5)

        var ui = PhoneUi(
            loaded = true, access = true, mode = mode, date = date, isToday = date == today,
            screenMs = screen, helpsMs = covered.sumOf { it.helpsMs } / n, neutralMs = covered.sumOf { it.neutralMs } / n, driftMs = covered.sumOf { it.driftMs } / n,
            apps = top, otherMs = rest.sumOf { it.ms }, otherCount = rest.size, bars = bars, coveredDays = covered.size,
        )
        if (mode == PhoneMode.DAY) {
            val row = days[date.toEpochDay()]
            val (ds, de) = w.bounds(date)
            val span = (de - ds).toFloat()
            val strip = pieces.filter { it.end > ds && it.start < de }.map { StripPiece((it.start - ds) / span, (it.end - ds) / span, it.kind) }
            val zone = c.clock.zone()
            val blocks = c.db.tasks().plannedForOnce(date).filter { it.scheduledStart != null && it.scheduledEnd != null }
                .map { ((it.scheduledStart!!.toEpochMilli() - ds) / span) to ((it.scheduledEnd!!.toEpochMilli() - ds) / span) }
            // The usual same weekday: only with at least 3 earlier ones.
            val earlier = w.dao.days(date.minusDays(56).toEpochDay(), date.minusDays(1).toEpochDay())
                .filter { LocalDate.ofEpochDay(it.date).dayOfWeek == date.dayOfWeek && it.coveredMs >= fullDay }
            val usual = if (earlier.size >= 3 && row != null && (row.coveredMs >= fullDay || date == today)) {
                val med = earlier.map { it.screenMs }.sorted()[earlier.size / 2]
                // Today is still going: compare with the usual by this time of day.
                val sofar = if (date == today) {
                    val frac = ((System.currentTimeMillis() - ds).toDouble() / (de - ds)).coerceIn(0.0, 1.0)
                    (med * typicalShareBy(earlier.map { it.date }, frac)).toLong()
                } else med
                ((row.screenMs - sofar) / 60_000L).toInt()
            } else null
            val dayCheckIns = w.dao.checkInsSince(ds).filter { it.askedAt < de }
            val facts = row?.let {
                Facts(
                    it.unlocks, (it.longestStretchMs / 60_000L).toInt(),
                    it.firstUse?.let { t -> com.gurnoor.orbit.ui.Format.time(Instant.ofEpochMilli(t).atZone(zone).toLocalTime()) },
                    it.lastUse?.let { t -> com.gurnoor.orbit.ui.Format.time(Instant.ofEpochMilli(t).atZone(zone).toLocalTime()) },
                    (it.afterBedMs / 60_000L).toInt(), dayCheckIns.size, dayCheckIns.count { ci -> ci.reply == "CHATTING" },
                )
            }
            ui = ui.copy(
                screenMs = row?.takeIf { it.coveredMs > 0 }?.screenMs, helpsMs = row?.helpsMs ?: 0, driftMs = row?.driftMs ?: 0,
                neutralMs = row?.let { (it.screenMs - it.helpsMs - it.driftMs).coerceAtLeast(0) } ?: 0,
                usualDelta = usual, coveredFraction = row?.let { (it.coveredMs / (de - ds).toFloat()).coerceIn(0f, 1f) } ?: 0f,
                strip = strip, blocks = blocks, facts = facts, apps = top,
            )
            ui = ui.copy(pattern = runCatching { PatternFinder.find(patternDays(today)) }.getOrNull())
        }
        return ui
    }

    /** Share of a usual day's screen time that happens by [frac] of the day (from the same weekdays' sessions). */
    private suspend fun typicalShareBy(dates: List<Long>, frac: Double): Double {
        val shares = dates.mapNotNull { e ->
            val d = LocalDate.ofEpochDay(e)
            val (ds, de) = w.bounds(d)
            val ps = w.pieces(ds, de)
            val total = ps.sumOf { it.end - it.start }.toDouble()
            if (total <= 0) null else ps.sumOf { p -> (minOf(p.end, ds + ((de - ds) * frac).toLong()) - p.start).coerceAtLeast(0) } / total
        }
        return if (shares.isEmpty()) frac else shares.sorted()[shares.size / 2]
    }

    private fun kindOf(a: UsageAppEntity) = runCatching { AppKind.valueOf(a.kind) }.getOrDefault(AppKind.NEUTRAL)

    // ---------- Patterns (P3) ----------

    private suspend fun patternDays(today: LocalDate): List<PatternFinder.Day> {
        val from = today.minusDays(90)
        val days = w.dao.days(from.toEpochDay(), today.minusDays(1).toEpochDay())
        if (days.isEmpty()) return emptyList()
        val apps = w.dao.apps().associateBy { it.id }
        val zone = c.clock.zone()
        val bounds = w.dayBounds()
        // Everything for the 90 days in a handful of queries, then only lookups.
        val (start, _) = bounds(from)
        val end = System.currentTimeMillis()
        val tasks = c.db.tasks().inDays(from, today, from.atStartOfDay())
        val byPlanned = tasks.groupBy { it.plannedFor }
        val doneOn = tasks.filter { it.status == TaskStatus.DONE && it.completedAt != null }.groupingBy { it.completedAt!!.toLocalDate() }.eachCount()
        val unlocks = w.dao.eventTimes(com.gurnoor.orbit.wellbeing.EventType.KEYGUARD_HIDDEN, start, end)
        val pieces = w.pieces(start, end)
        val sleeps = c.db.log().sleepBetween(from, today).first().associateBy { it.date }
        val moods = c.db.log().moodsBetween(from, today).first().associateBy { it.date }
        return days.map { row ->
            val d = LocalDate.ofEpochDay(row.date)
            val (_, de) = bounds(d)
            val elevenPm = d.atTime(23, 0).atZone(zone).toInstant().toEpochMilli()
            val late = SessionBuilder.between(pieces, elevenPm - 172_800_000L, de) { it.start }
                .filter { it.end > elevenPm && it.kind == AppKind.DRIFT }
                .map { it.copy(start = maxOf(it.start, elevenPm), end = minOf(it.end, de)) }
            val lateMin = (late.sumOf { it.end - it.start } / 60_000L).toInt()
            val lateApp = late.groupBy { it.appId }.maxByOrNull { (_, l) -> l.sumOf { it.end - it.start } }?.key?.let { apps[it]?.label }
            val sleepMin = sleeps[d.plusDays(1)]?.let { ((it.wakeAt.toEpochMilli() - it.bedAt.toEpochMilli()) / 60_000L).toInt() }?.takeIf { it in 120..900 }
            val mood = moods[d]?.mood
            val deepBlocks = byPlanned[d].orEmpty().filter { it.effectiveSize == TaskSize.DEEP && it.scheduledStart != null && it.scheduledEnd != null && it.status != TaskStatus.LET_GO }
            val deepUnlocks = if (deepBlocks.isEmpty()) null else deepBlocks.sumOf { t -> SessionBuilder.between(unlocks, t.scheduledStart!!.toEpochMilli(), t.scheduledEnd!!.toEpochMilli()) { it }.size }
            val wake = sleeps[d]?.wakeAt?.toEpochMilli()
            val firstLook = if (wake != null && row.firstUse != null) ((row.firstUse - wake) / 60_000L).toInt().takeIf { it in 0..600 } else null
            val done = doneOn[d] ?: 0
            PatternFinder.Day(
                d, covered = row.coveredMs >= 20 * 3_600_000L,
                lateDriftMin = lateMin, lateDriftApp = lateApp, sleepMin = sleepMin, driftMin = (row.driftMs / 60_000L).toInt(),
                moodGood = mood?.let { it == Mood.HAPPY || it == Mood.CALM },
                deepUnlocks = deepUnlocks, deepDone = if (deepBlocks.isEmpty()) null else deepBlocks.all { it.status == TaskStatus.DONE },
                firstLookMin = firstLook, doneCount = done,
            )
        }
    }

    // ---------- Labels (§8.4) ----------

    private suspend fun suggestions(): List<LabelSuggestion>? {
        val today = c.clock.today()
        val week = w.dao.appDays(today.minusDays(7).toEpochDay(), today.toEpochDay()).groupBy { it.appId }.mapValues { (_, l) -> l.sumOf { it.ms } }
        if (week.isEmpty()) return null
        val apps = w.dao.apps().associateBy { it.id }
        return week.entries.sortedByDescending { it.value }.take(8).mapNotNull { (id, ms) ->
            val a = apps[id] ?: return@mapNotNull null
            LabelSuggestion(a, ms, if (a.kindConfirmed) kindOf(a) else suggest(a.packageName))
        }
    }

    /** Short-video and social feeds start as a Drift suggestion; everything else Neutral. Messaging stays Neutral. */
    private fun suggest(pkg: String): AppKind {
        if (pkg in MESSAGING) return AppKind.NEUTRAL
        // Only known short-video and social feeds; Android's app categories are too loose (mail apps call themselves social).
        return if (pkg in FEEDS) AppKind.DRIFT else AppKind.NEUTRAL
    }

    /** "Looks right": every label confirmed; the whole history is re-read with them. */
    fun confirmLabels(choices: Map<Long, AppKind>) = viewModelScope.launch(Dispatchers.IO) {
        choices.forEach { (id, k) -> w.dao.setKind(id, k.name) }
        c.settings.update { it.copy(phoneLabelsReviewed = true) }
        w.relabel()
        _ui.value = build(_ui.value.mode, _ui.value.date).copy(review = null)
    }

    fun reviewLabels() = viewModelScope.launch(Dispatchers.IO) { _ui.value = _ui.value.copy(review = suggestions()) }

    fun laterLabels() { _ui.value = _ui.value.copy(review = null) }

    fun setKind(app: AppRow, k: AppKind) = viewModelScope.launch(Dispatchers.IO) {
        w.dao.setKind(app.appId, k.name)
        w.relabel()
        _ui.value = build(_ui.value.mode, _ui.value.date).copy(review = null)
        _detail.value?.let { if (it.app.appId == app.appId) _detail.value = it.copy(app = it.app.copy(kind = k)) }
    }

    fun setCheckIn(app: AppRow, on: Boolean) = viewModelScope.launch(Dispatchers.IO) {
        w.dao.setCheckIn(app.appId, on)
        com.gurnoor.orbit.wellbeing.CheckIns.arm(c.appContext)
        _detail.value?.let { if (it.app.appId == app.appId) _detail.value = it.copy(app = it.app.copy(checkIn = on)) }
    }

    // ---------- One app: last 4 weeks, times of day, longest stretches ----------

    fun open(app: AppRow) = viewModelScope.launch(Dispatchers.IO) {
        val today = c.clock.today()
        val from = today.minusDays(27)
        val days = w.dao.appDaysFor(app.appId, from.toEpochDay(), today.toEpochDay()).associate { LocalDate.ofEpochDay(it.date) to it.ms }
        val list = generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(today) }.map { it to (days[it] ?: 0L) }.toList()
        val (start, _) = w.bounds(from)
        val pieces = w.pieces(start, System.currentTimeMillis()).filter { it.appId == app.appId }
        val zone = ZoneId.systemDefault()
        val hours = MutableList(24) { 0L }
        pieces.forEach { p ->
            var t = p.start
            while (t < p.end) {
                val h = Instant.ofEpochMilli(t).atZone(zone)
                val next = minOf(p.end, h.withMinute(0).withSecond(0).withNano(0).plusHours(1).toInstant().toEpochMilli())
                hours[h.hour] += next - t
                t = next
            }
        }
        val stretches = pieces.groupBy { it.stretchStart }.map { (s, l) -> Instant.ofEpochMilli(s) to (l.sumOf { it.end - it.start } / 60_000L).toInt() }
            .sortedByDescending { it.second }.take(3)
        _detail.value = AppDetail(app, list, hours, stretches)
    }

    fun closeDetail() { _detail.value = null }

    companion object {
        val FEEDS = setOf(
            "com.instagram.android", "com.zhiliaoapp.musically", "com.ss.android.ugc.trill", "com.facebook.katana", "com.snapchat.android",
            "com.twitter.android", "com.reddit.frontpage", "com.google.android.youtube", "com.pinterest", "com.instagram.barcelona",
        )
        val MESSAGING = setOf("com.whatsapp", "org.telegram.messenger", "org.thoughtcrime.securesms", "com.google.android.apps.messaging", "com.samsung.android.messaging", "com.discord")
        val WEEKDAYS: List<DayOfWeek> = DayOfWeek.entries
    }
}
