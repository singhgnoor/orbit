package com.gurnoor.orbit.wellbeing

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Process
import androidx.room.withTransaction
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Phone wellbeing data (ORBIT_3_SPEC Part E). Owns wellbeing.db. This package never touches the
 * network and never logs: no package names, no counts (PrivacyGuardTest checks the source).
 *
 * [bedtimeFor] returns the confirmed bedtime for the night after a date (or null).
 * [dayStartMinutes] is the user's day boundary (04:00 by default).
 */
class Wellbeing(
    private val context: Context,
    private val dayStartMinutes: suspend () -> Int,
    private val bedtimeFor: suspend (LocalDate) -> Instant?,
) {
    val db: WellbeingDatabase by lazy { WellbeingDatabase.build(context) }
    val dao: WellbeingDao get() = db.dao()
    private val mutex = Mutex()

    // ---------- Access ----------

    fun hasAccess(): Boolean = runCatching {
        val ops = context.getSystemService(AppOpsManager::class.java)
        ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName) == AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)

    /** Packages that are never "apps": home screens, Orbit itself, system UI. */
    fun excludedPackages(): Set<String> {
        val home = runCatching {
            context.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_ALL)
                .map { it.activityInfo.packageName }
        }.getOrDefault(emptyList())
        return home.toSet() + context.packageName + "com.gurnoor.orbit" + "com.gurnoor.orbit.dev" + SessionBuilder.ALWAYS_EXCLUDED
    }

    // ---------- Collecting ----------

    private val source = object : UsageCollector.Source {
        override fun read(from: Long, to: Long): List<RawEvent>? {
            if (!hasAccess()) return null
            return runCatching {
                val usm = context.getSystemService(UsageStatsManager::class.java)
                val it = usm.queryEvents(from, to)
                val out = ArrayList<RawEvent>(4096)
                val e = UsageEvents.Event()
                while (it.hasNextEvent()) {
                    it.getNextEvent(e)
                    out += RawEvent(e.timeStamp, e.eventType, e.packageName ?: "", e.className)
                }
                out
            }.getOrNull()
        }
    }

    /** Room-backed store with in-memory id caches for one collect. */
    private inner class RoomStore : UsageCollector.Store {
        private val appIds = HashMap<String, Long>()
        private val classIds = HashMap<String, Long>()
        var pendingInserts: List<RawEvent> = emptyList()
        var inserted = 0
        var lastTs: Long? = null
        val newCoverage = mutableListOf<Pair<Long, Long>>()
        override fun lastEventTs(): Long? = lastTs
        override fun insert(events: List<RawEvent>): Int { pendingInserts = events; return 0 }
        override fun addCoverage(from: Long, to: Long) { newCoverage += from to to }

        suspend fun flush(now: Long) {
            if (appIds.isEmpty()) dao.apps().forEach { appIds[it.packageName] = it.id }
            if (classIds.isEmpty()) dao.classes().forEach { classIds[it.name] = it.id }
            val rows = ArrayList<UsageEventEntity>(pendingInserts.size)
            for (e in pendingInserts) {
                if (e.pkg.isEmpty()) continue
                val appId = appIds[e.pkg] ?: run {
                    dao.insertApp(UsageAppEntity(packageName = e.pkg, label = labelOf(e.pkg), checkIn = e.pkg in DEFAULT_CHECK_IN, firstSeen = e.ts, lastSeen = e.ts))
                    dao.app(e.pkg)!!.id.also { appIds[e.pkg] = it }
                }
                val classId = e.cls?.takeIf { it.isNotEmpty() }?.let { name ->
                    classIds[name] ?: run {
                        dao.insertClass(UsageClassEntity(name = name))
                        dao.classId(name)!!.also { classIds[name] = it }
                    }
                } ?: 0L
                rows += UsageEventEntity(ts = e.ts, type = e.type, appId = appId, classId = classId)
            }
            rows.chunked(500).forEach { chunk -> inserted += dao.insertEvents(chunk).count { it != -1L } }
            // lastSeen per app, so the list shows when an app was last in use.
            rows.groupBy { it.appId }.forEach { (id, r) -> dao.touchApp(id, r.maxOf { it.ts }) }
            if (newCoverage.isNotEmpty()) {
                val merged = mergeIntervals(dao.coverage().map { it.fromTs to it.toTs } + newCoverage)
                dao.replaceCoverage(merged.map { UsageCoverageEntity(fromTs = it.first, toTs = it.second) })
            }
            recordOffset(now)
        }
    }

    data class CollectResult(val inserted: Int, val gap: Boolean, val noAccess: Boolean)

    /** Copy new events out of Android, then rebuild the days they touched. Safe to call often. */
    suspend fun collect(now: Long = System.currentTimeMillis()): CollectResult = mutex.withLock {
        val store = RoomStore()
        store.lastTs = dao.lastTs()
        val r = UsageCollector(source, store).collect(now)
        if (r.noAccess) return@withLock CollectResult(0, false, true)
        db.withTransaction { store.flush(now) }
        // Nothing new happened: the stored days are already right (a check-in tick every 10 minutes lands here often).
        if (store.inserted > 0) {
            val from = r.coveredFrom?.let { minOf(it, store.lastTs ?: it) } ?: now
            rebuild(from - 6 * HOUR, now)
        }
        CollectResult(store.inserted, r.gap != null, false)
    }

    private suspend fun recordOffset(now: Long) {
        val zone = ZoneId.systemDefault()
        val offset = zone.rules.getOffset(Instant.ofEpochMilli(now)).totalSeconds / 60
        val last = dao.offsets().lastOrNull()
        if (last == null || last.zoneId != zone.id || last.offsetMinutes != offset) dao.insertOffset(UsageOffsetEntity(now, zone.id, offset))
    }

    private fun labelOf(pkg: String): String = runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)

    /** Refresh labels of apps still installed (an uninstalled app keeps its last label). */
    suspend fun refreshLabels() {
        for (a in dao.apps()) {
            val l = labelOf(a.packageName)
            if (l != a.packageName && l != a.label) dao.setLabel(a.id, l)
        }
    }

    // ---------- Derived data ----------

    private suspend fun zones(): List<Pair<Long, ZoneId>> = dao.offsets().mapNotNull { o -> runCatching { o.ts to ZoneId.of(o.zoneId) }.getOrNull() }

    /** Rebuild sessions and day rows for every day touching [from, to]. */
    suspend fun rebuild(from: Long, to: Long) {
        val dayStart = dayStartMinutes()
        val zones = zones()
        val fallback = ZoneId.systemDefault()
        rebuildDays(DayCutter.dateOf(from, dayStart, zones, fallback), DayCutter.dateOf(to, dayStart, zones, fallback))
    }

    private suspend fun rebuildDays(firstDate: LocalDate, lastDate: LocalDate) {
        val dayStart = dayStartMinutes()
        val zones = zones()
        val fallback = ZoneId.systemDefault()
        val (rangeStart, _) = DayCutter.bounds(firstDate, dayStart, zones, fallback)
        val (_, rangeEnd) = DayCutter.bounds(lastDate, dayStart, zones, fallback)
        val now = System.currentTimeMillis()
        // Read a little before and after, so an app opened before the range or closed after it is seen whole.
        val readTo = minOf(rangeEnd + 6 * HOUR, now + 1)
        val events = dao.eventsBetween(rangeStart - 6 * HOUR, readTo).map { RawEvent(it.ts, it.type, it.pkg, it.cls) }
        val excluded = excludedPackages()
        val sessions = SessionBuilder.sessions(events, excluded, now = if (readTo > now) now else null)
        val stretches = SessionBuilder.stretches(sessions)
        val stretchOf = SessionBuilder.StretchIndex(stretches)
        // How far back a day must look for something still running at its start.
        val longest = maxOf(sessions.maxOfOrNull { it.ms } ?: 0L, stretches.maxOfOrNull { it.end - it.start } ?: 0L)
        val apps = dao.apps().associateBy { it.packageName }
        val kinds: (String) -> AppKind = { p -> apps[p]?.kind?.let { k -> runCatching { AppKind.valueOf(k) }.getOrNull() } ?: AppKind.NEUTRAL }
        val chatting = dao.checkInsSince(rangeStart - 6 * HOUR).filter { it.reply == "CHATTING" }.map { it.sessionStart }.toSet()
        val unlocks = events.filter { it.type == EventType.KEYGUARD_HIDDEN }.map { it.ts }
        val coverage = dao.coverage().map { it.fromTs to it.toTs }

        db.withTransaction {
            dao.deleteSessions(rangeStart, rangeEnd)
            dao.insertSessions(sessions.filter { it.start in rangeStart until rangeEnd && !it.open }.mapNotNull { s ->
                val appId = apps[s.pkg]?.id ?: return@mapNotNull null
                val st = stretchOf.of(s)
                UsageSessionEntity(appId = appId, start = s.start, end = s.end, stretchStart = st?.start ?: s.start)
            })
            var d = firstDate
            while (!d.isAfter(lastDate)) {
                val (ds, de) = DayCutter.bounds(d, dayStart, zones, fallback)
                val bed = bedtimeFor(d)?.toEpochMilli() ?: DayCutter.bounds(d.plusDays(1), 0, zones, fallback).first
                // Each day gets only its own part: handing it everything made a rebuild quadratic (81 s for six months).
                val sum = SessionBuilder.day(
                    ds, de,
                    SessionBuilder.between(sessions, ds - longest, de) { it.start },
                    SessionBuilder.between(stretches, ds - longest, de) { it.start },
                    SessionBuilder.between(unlocks, ds, de) { it },
                    kinds, chatting, bed,
                )
                val covered = SessionBuilder.unionMs(coverage.mapNotNull { (a, b) -> (maxOf(a, ds) to minOf(b, de)).takeIf { it.second > it.first } })
                dao.upsertDay(UsageDayEntity(
                    date = d.toEpochDay(), screenMs = sum.screenMs, unlocks = sum.unlocks, longestStretchMs = sum.longestStretchMs,
                    longestStretchAppId = sum.longestStretchPkg?.let { apps[it]?.id }, driftMs = sum.driftMs, helpsMs = sum.helpsMs,
                    firstUse = sum.firstUse, lastUse = sum.lastUse, afterBedMs = sum.afterBedMs, coveredMs = covered, computedAt = now,
                ))
                dao.clearAppDays(d.toEpochDay())
                dao.insertAppDays(sum.apps.mapNotNull { a -> apps[a.pkg]?.let { UsageAppDayEntity(d.toEpochDay(), it.id, a.ms, a.opens) } })
                d = d.plusDays(1)
            }
        }
    }

    /** Rebuild every derived row from the raw history (after a better algorithm), two weeks at a time to keep memory flat. */
    suspend fun rebuildAll() = mutex.withLock {
        val first = dao.firstTs() ?: return@withLock
        val dayStart = dayStartMinutes()
        val zones = zones()
        val fallback = ZoneId.systemDefault()
        val last = DayCutter.dateOf(System.currentTimeMillis(), dayStart, zones, fallback)
        var d = DayCutter.dateOf(first, dayStart, zones, fallback)
        while (!d.isAfter(last)) {
            val end = minOf(d.plusDays(13), last)
            rebuildDays(d, end)
            d = end.plusDays(1)
        }
    }

    /** After a label change: every day's drift / helps, from what is already stored. The raw history isn't read. */
    suspend fun relabel() = mutex.withLock {
        val kinds = dao.apps().associate { a -> a.id to (runCatching { AppKind.valueOf(a.kind) }.getOrNull() ?: AppKind.NEUTRAL) }
        val dayStart = dayStartMinutes()
        val zones = zones()
        val fallback = ZoneId.systemDefault()
        val chatting = dao.allCheckIns().filter { it.reply == "CHATTING" }.map { it.sessionStart }.distinct().flatMap { dao.sessionsOfStretch(it) }.flatMap { s ->
            // A session across 04:00 counts on both days, each its own part.
            val first = DayCutter.dateOf(s.start, dayStart, zones, fallback)
            listOf(first, first.plusDays(1)).mapNotNull { d ->
                val (ds, de) = DayCutter.bounds(d, dayStart, zones, fallback)
                (minOf(s.end, de) - maxOf(s.start, ds)).takeIf { it > 0 }?.let { SessionBuilder.ChattingPiece(d.toEpochDay(), s.appId, it) }
            }
        }
        val rows = dao.appDays(0, Long.MAX_VALUE).map { SessionBuilder.AppMs(it.date, it.appId, it.ms) }
        val totals = SessionBuilder.relabel(rows, chatting) { kinds[it] ?: AppKind.NEUTRAL }
        db.withTransaction { for ((day, t) in totals) dao.setDayKinds(day, t.driftMs, t.helpsMs) }
    }

    // ---------- Now ----------

    /** The app in front right now and its stretch, from the last hour of stored events. */
    suspend fun currentStretch(now: Long = System.currentTimeMillis()): Stretch? {
        val events = dao.eventsBetween(now - 2 * HOUR, now + 1).map { RawEvent(it.ts, it.type, it.pkg, it.cls) }
        return SessionBuilder.currentStretch(events, excludedPackages(), now)
    }

    // ---------- Reading for screens (P1, P4, the evening line) ----------

    /** Day bounds (epoch ms) for a 04:00-boundary date, time zones included. */
    suspend fun bounds(date: LocalDate): Pair<Long, Long> =
        DayCutter.bounds(date, dayStartMinutes(), zones(), ZoneId.systemDefault())

    /** The same as a plain function, for reading many days without asking for the settings each time. */
    suspend fun dayBounds(): (LocalDate) -> Pair<Long, Long> {
        val dayStart = dayStartMinutes()
        val zones = zones()
        val fallback = ZoneId.systemDefault()
        return { DayCutter.bounds(it, dayStart, zones, fallback) }
    }

    /** One stored session with its app's kind, for the day strip. */
    data class Piece(val start: Long, val end: Long, val appId: Long, val kind: AppKind, val stretchStart: Long)

    suspend fun pieces(from: Long, to: Long): List<Piece> {
        val apps = dao.apps().associateBy { it.id }
        return dao.sessionsBetween(from, to).map { s ->
            Piece(maxOf(s.start, from), minOf(s.end, to), s.appId, apps[s.appId]?.kind?.let { k -> runCatching { AppKind.valueOf(k) }.getOrNull() } ?: AppKind.NEUTRAL, s.stretchStart)
        }
    }

    /** How much of [from, to] Orbit has events for (honest gaps). */
    suspend fun coveredMs(from: Long, to: Long): Long =
        SessionBuilder.unionMs(dao.coverage().mapNotNull { c -> (maxOf(c.fromTs, from) to minOf(c.toTs, to)).takeIf { it.second > it.first } })

    /**
     * P4 · Block quiet: minutes away from the phone during a block and pickups. Time in a Helps app
     * counts as working time. Null when the block isn't covered by data.
     */
    suspend fun blockQuiet(from: Long, to: Long): Pair<Int, Int>? {
        if (to <= from || coveredMs(from, to) < (to - from) * 9 / 10) return null
        val events = dao.eventsBetween(from - 6 * HOUR, to + 1).map { RawEvent(it.ts, it.type, it.pkg, it.cls) }
        val apps = dao.apps().associateBy { it.packageName }
        val sessions = SessionBuilder.sessions(events, excludedPackages(), now = null)
            .filter { apps[it.pkg]?.kind != AppKind.HELPS.name }
            .mapNotNull { s -> (maxOf(s.start, from) to minOf(s.end, to)).takeIf { it.second > it.first } }
        val used = SessionBuilder.unionMs(sessions)
        val pickups = events.count { it.type == EventType.KEYGUARD_HIDDEN && it.ts in from until to }
        return ((to - from - used) / 60_000L).toInt() to pickups
    }

    suspend fun app(pkg: String) = dao.app(pkg)
    suspend fun checkInsSince(from: Long) = dao.checkInsSince(from)

    companion object {
        const val HOUR = 3_600_000L
        /** On for Instagram at first (§8.5); any other app is switched on in Settings → Phone. */
        val DEFAULT_CHECK_IN = setOf("com.instagram.android")
    }
}
