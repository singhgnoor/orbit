package com.gurnoor.orbit.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import com.gurnoor.orbit.domain.ColorKind
import com.gurnoor.orbit.domain.ColourPicker
import com.gurnoor.orbit.domain.EventSource
import com.gurnoor.orbit.domain.OrbitEventKind
import com.gurnoor.orbit.domain.SessionFollow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** Calendar permission state, re-checked on every resume. */
data class CalendarAccess(val read: Boolean, val write: Boolean)

/** Everything a screen needs to know before offering a write (CALENDAR_SPEC 6.1). */
data class CalendarState(
    val access: CalendarAccess,
    /** The Orbit calendar, when picked and still there and writable. */
    val orbitCalendar: CalendarSource?,
    val fake: Boolean,
) {
    val canRead: Boolean get() = fake || access.read
    /** Write offers appear only with permission AND an Orbit calendar. */
    val canWrite: Boolean get() = fake || (access.write && orbitCalendar != null)
}

/** One event on a DayClock day, with its ledger row when Orbit wrote it. */
data class DayEvent(
    val event: ProviderEvent,
    val start: ZonedDateTime,
    val end: ZonedDateTime,
    val ledger: OrbitEventEntity?,
    /** A weekly rhythm's session (ORBIT_4_SPEC §9): always read from Orbit, never from its calendar event. */
    val session: LiveSession? = null,
) {
    val isBig3: Boolean get() = ledger?.source == EventSource.BIG3
}

data class DayView(val date: LocalDate, val timed: List<DayEvent>, val allDay: List<DayEvent>)

/** Reads a DayClock day (CALENDAR_SPEC 5.7). */
interface DayReader {
    fun day(date: LocalDate): Flow<DayView?>
    suspend fun dayOnce(date: LocalDate): DayView?
}

/** Writes only to the Orbit calendar, only from a tap (CALENDAR_SPEC 5.6). */
interface CalendarWriter {
    /** Inserts, or updates in place when [sourceRef] already has an event. Null = nothing written. */
    suspend fun add(draft: EventDraft, kind: OrbitEventKind, source: EventSource, sourceRef: String?, signature: String? = null): OrbitEventEntity?
    /** False when the event is gone in Google; the ledger row is then dropped quietly. */
    suspend fun update(ledgerId: Long, draft: EventDraft): Boolean
    /** Undo: deletes the event and its ledger row. */
    suspend fun remove(ledgerId: Long): Boolean
}

/** The provider or the debug fake: same operations, so screens never know which one they use. */
interface CalendarBackend {
    fun calendars(): List<CalendarSource>
    fun instances(from: Instant, to: Instant, calendarIds: Set<Long>): List<ProviderEvent>
    fun insert(calendar: CalendarSource, draft: EventDraft): Long?
    fun update(calendar: CalendarSource, eventId: Long, draft: EventDraft): Boolean
    fun setSkipped(calendar: CalendarSource, eventId: Long, skip: List<Instant>): Boolean
    fun delete(calendar: CalendarSource?, eventId: Long): Boolean
    fun eventTimes(eventId: Long): EventTimes?
    /** Many at once; an id missing from the map is gone. Null = the calendar couldn't be read. */
    fun eventTimes(ids: Collection<Long>): Map<Long, EventTimes>?
}

private class ProviderBackend(val p: CalendarProvider) : CalendarBackend {
    override fun calendars() = p.calendars()
    override fun instances(from: Instant, to: Instant, calendarIds: Set<Long>) = p.instances(from, to, calendarIds)
    override fun insert(calendar: CalendarSource, draft: EventDraft) = p.insert(calendar, draft)
    override fun update(calendar: CalendarSource, eventId: Long, draft: EventDraft) = p.update(calendar, eventId, draft)
    override fun setSkipped(calendar: CalendarSource, eventId: Long, skip: List<Instant>) = p.setSkipped(calendar, eventId, skip)
    override fun delete(calendar: CalendarSource?, eventId: Long) = p.delete(calendar, eventId)
    override fun eventTimes(eventId: Long) = p.eventTimes(eventId)
    override fun eventTimes(ids: Collection<Long>) = p.eventTimes(ids)
}

/**
 * Orchestrates reading and writing (docs/notes/g-calendar-writes.md, i-reading-a-day.md):
 * - one write lock + the ledger's sourceRef → double taps make one event, edits update in place;
 * - reconcile drops ledger rows for events deleted in Google and follows moved ones;
 * - the debug fake calendar swaps in behind the same interfaces.
 */
@OptIn(FlowPreview::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class CalendarService(
    private val context: Context,
    private val settings: SettingsStore,
    private val db: OrbitDatabase,
    private val clock: AppClock,
    val fakeCalendar: FakeCalendar,
) : DayReader, CalendarWriter {

    val provider = CalendarProvider(context)
    private val real = ProviderBackend(provider)
    private val writeLock = Mutex()
    private val reconcileLock = Mutex()
    @Volatile private var lastReconcile = 0L

    private val _access = MutableStateFlow(readAccess())
    val access: StateFlow<CalendarAccess> = _access

    /** Resume, our own writes, time-zone changes. */
    private val pokes = MutableSharedFlow<Unit>(extraBufferCapacity = 8)

    private fun readAccess() = CalendarAccess(provider.canRead(), provider.canWrite())

    /** The first C1 offer asks for the calm explainer (CALENDAR_SPEC 6.1). */
    val explainerRequested = MutableStateFlow(false)
    fun requestExplainer() { explainerRequested.value = true }

    fun refreshAccess() {
        _access.value = readAccess()
        pokes.tryEmit(Unit)
    }

    private suspend fun backend(): CalendarBackend = if (settings.current().useFakeCalendar) fakeCalendar else real

    /** Provider changes (debounced 500 ms) + pokes + time-zone changes. Starts with one emission. */
    private val changes: Flow<Unit> = merge(
        callbackFlow {
            val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) { trySend(Unit) }
            }
            val ok = runCatching { context.contentResolver.registerContentObserver(CalendarContract.CONTENT_URI, true, observer) }.isSuccess
            awaitClose { if (ok) context.contentResolver.unregisterContentObserver(observer) }
        }.debounce(500),
        callbackFlow {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(c: Context?, i: Intent?) { trySend(Unit) }
            }
            val filter = IntentFilter().apply { addAction(Intent.ACTION_TIMEZONE_CHANGED); addAction(Intent.ACTION_TIME_CHANGED) }
            ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            awaitClose { runCatching { context.unregisterReceiver(receiver) } }
        },
        pokes,
        fakeCalendar.changes,
    ).onStart { emit(Unit) }.conflate()

    // ---------- calendars ----------

    suspend fun calendars(): List<CalendarSource> = withContext(Dispatchers.IO) { backend().calendars() }

    /** The Orbit calendar: the picked one if still writable, else an exact "Orbit" on a Google account (saved once). */
    suspend fun orbitCalendar(): CalendarSource? = withContext(Dispatchers.IO) {
        val s = settings.current()
        val cals = backend().calendars()
        if (s.useFakeCalendar) return@withContext cals.firstOrNull { it.id == FakeCalendar.ORBIT_ID }
        s.orbitCalendarId?.let { id -> cals.firstOrNull { it.id == id && it.writable }?.let { return@withContext it } }
        if (s.orbitCalendarId != null) return@withContext null
        val auto = cals.firstOrNull { it.isGoogle && it.writable && it.name.trim() == ORBIT_NAME } ?: return@withContext null
        settings.update { it.copy(orbitCalendarId = auto.id, orbitCalendarNoticeShown = false) }
        auto
    }

    /** Effective "Show on your day" set, always including the Orbit calendar. */
    suspend fun visibleIds(cals: List<CalendarSource>? = null): Set<Long> = withContext(Dispatchers.IO) {
        val s = settings.current()
        val all = cals ?: backend().calendars()
        val chosen = s.visibleCalendarIds
            ?: s.calendarIds.mapNotNull { it.toLongOrNull() }.toSet().takeIf { it.isNotEmpty() }
            ?: all.filter { it.defaultVisible }.map { it.id }.toSet()
        val orbit = if (s.useFakeCalendar) FakeCalendar.ORBIT_ID else s.orbitCalendarId
        (chosen + listOfNotNull(orbit)).filter { id -> all.any { it.id == id } }.toSet()
    }

    val state: Flow<CalendarState> = combine(access, settings.settings.map { Triple(it.useFakeCalendar, it.orbitCalendarId, it.visibleCalendarIds) }.distinctUntilChanged(), changes) { a, sv, _ -> a to sv.first }
        .mapLatest { (a, fake) -> CalendarState(a, if (fake || a.read) orbitCalendar() else null, fake) }
        .distinctUntilChanged()
        .flowOn(Dispatchers.IO)

    // ---------- reading ----------

    override fun day(date: LocalDate): Flow<DayView?> = dayFlow { date }

    /** A day also without calendar access: then it holds only what Orbit itself knows. */
    fun dayInOrbit(date: LocalDate): Flow<DayView> = daysFlow(listOf(date)).map { it.views.first() }

    suspend fun dayInOrbitOnce(date: LocalDate): DayView = dayOnce(date) ?: local(listOf(date), settings.current(), db.week().liveOnce()).first()

    /** Days read together. [fromCalendar] false = no access, so only Orbit's own sessions are in [views]. */
    data class Days(val views: List<DayView>, val fromCalendar: Boolean)

    fun daysFlow(dates: List<LocalDate>): Flow<Days> = refreshes { sessions ->
        if (!settings.current().useFakeCalendar && !access.value.read) Days(local(dates, settings.current(), sessions), false)
        else { reconcileThrottled(); Days(read(dates), true) }
    }

    private fun <T> refreshes(f: suspend (List<LiveSession>) -> T): Flow<T> =
        combine(
            access,
            settings.settings.map { listOf(it.useFakeCalendar, it.visibleCalendarIds, it.orbitCalendarId, it.calendarIds, it.colourMap) }.distinctUntilChanged(),
            changes, db.week().live().distinctUntilChanged(),
        ) { _, _, _, sessions -> sessions }.mapLatest { f(it) }.flowOn(Dispatchers.IO)

    /** A day picked fresh on every refresh (e.g. "tomorrow", which moves at 04:00). */
    fun dayFlow(date: () -> LocalDate): Flow<DayView?> = refreshes {
        if (!settings.current().useFakeCalendar && !access.value.read) null else {
            reconcileThrottled()
            read(listOf(date())).first()
        }
    }

    override suspend fun dayOnce(date: LocalDate): DayView? = withContext(Dispatchers.IO) {
        if (!settings.current().useFakeCalendar && !provider.canRead()) null else read(listOf(date)).first()
    }

    /** Everything timed in the visible calendars, minus what's on its way out. */
    suspend fun timed(from: Instant, to: Instant): List<ProviderEvent> = withContext(Dispatchers.IO) {
        val s = settings.current()
        if (!s.useFakeCalendar && !provider.canRead()) return@withContext emptyList()
        val b = backend()
        val skip = db.calendar().eventsOnce().filter { it.id in s.pendingRemovals || it.source == EventSource.RHYTHM }.map { it.calendarEventId }.toSet()
        b.instances(from, to, visibleIds(b.calendars())).filter { !it.allDay && it.eventId !in skip } +
            db.week().liveOnce().map { sessionEvent(it, s).event }.filter { it.end > from && it.begin < to }
    }

    /** A session as the day sees it. Wall-clock minutes, so a clock change never shifts it. */
    private fun sessionEvent(x: LiveSession, s: Settings): DayEvent {
        val start = x.date.atStartOfDay().plusMinutes(x.start.toLong()).atZone(clock.zone())
        val end = x.date.atStartOfDay().plusMinutes((x.start + x.minutes).toLong()).atZone(clock.zone())
        val colour = ColourPicker.colourFor(ColorKind.PERSONAL, s.colourMap)
        // Below zero, so it can never be taken for a real event's id.
        return DayEvent(ProviderEvent(-1 - x.id, 0, x.name, start.toInstant(), end.toInstant(), false, colour.key, 0, null), start, end, null, x)
    }

    private fun local(dates: List<LocalDate>, s: Settings, sessions: List<LiveSession>): List<DayView> =
        dates.map { d -> DayView(d, sessions.filter { it.date == d }.map { sessionEvent(it, s) }, emptyList()) }

    /** Each day's events, read in one go, plus Orbit's own sessions (their calendar copies are left out). */
    private suspend fun read(dates: List<LocalDate>): List<DayView> {
        val b = backend()
        val zone = clock.zone()
        val dc = clock.dayClock()
        val ids = visibleIds(b.calendars())
        val all = b.instances(dc.startOf(dates.min()).atZone(zone).toInstant(), dc.endOf(dates.max()).atZone(zone).toInstant(), ids)
        val s = settings.current()
        val ledger = db.calendar().eventsOnce().associateBy { it.calendarEventId }
        // Removed by the user but still being worked through: gone from here at once.
        val rows = all.filter { e -> ledger[e.eventId]?.let { it.id in s.pendingRemovals || it.source == EventSource.RHYTHM } != true }
        val sessions = local(dates, s, db.week().liveOnce())
        return dates.mapIndexed { i, d -> day(d, rows, ledger, zone).let { it.copy(timed = (it.timed + sessions[i].timed).sortedBy { e -> e.start.toInstant() }) } }
    }

    private fun day(date: LocalDate, rows: List<ProviderEvent>, ledger: Map<Long, OrbitEventEntity>, zone: ZoneId): DayView {
        val dc = clock.dayClock()
        val from = dc.startOf(date).atZone(zone)
        val to = dc.endOf(date).atZone(zone)
        val timed = ArrayList<DayEvent>()
        val allDay = ArrayList<DayEvent>()
        for (e in rows) {
            if (e.allDay) {
                // UTC dates; keep the row only if it covers this logical date (note i).
                val (s, en) = e.allDayDates
                if (!date.isBefore(s) && date.isBefore(en.coerceAtLeast(s.plusDays(1)))) {
                    allDay += DayEvent(e, s.atStartOfDay(zone), en.atStartOfDay(zone), ledger[e.eventId])
                }
            } else {
                if (!e.end.isAfter(from.toInstant()) || !e.begin.isBefore(to.toInstant())) continue
                timed += DayEvent(e, e.begin.atZone(zone), e.end.atZone(zone), ledger[e.eventId])
            }
        }
        return DayView(date, timed.sortedBy { it.start.toInstant() }, allDay)
    }

    // ---------- writing ----------

    override suspend fun add(draft: EventDraft, kind: OrbitEventKind, source: EventSource, sourceRef: String?, signature: String?): OrbitEventEntity? =
        withContext(Dispatchers.IO) {
            writeLock.withLock {
                val cal = orbitCalendar() ?: return@withLock null
                val b = backend()
                val dao = db.calendar()
                val existing = sourceRef?.let { dao.eventByRef(it) }?.takeIf { it.id !in settings.current().pendingRemovals }
                if (existing != null) {
                    if (b.update(cal, existing.calendarEventId, draft)) {
                        val row = existing.copy(title = draft.title, start = draft.start, end = draft.end, allDay = draft.allDay, kind = kind, colorKey = draft.colour?.key, signature = signature)
                        dao.updateEvent(row)
                        pokes.tryEmit(Unit)
                        return@withLock row
                    }
                    dao.deleteEvent(existing.id)
                }
                val id = b.insert(cal, draft) ?: return@withLock null
                val row = OrbitEventEntity(
                    calendarEventId = id, calendarId = cal.id, title = draft.title, start = draft.start, end = draft.end,
                    allDay = draft.allDay, kind = kind, colorKey = draft.colour?.key, source = source, sourceRef = sourceRef,
                    createdAt = Instant.now(), signature = signature,
                )
                val saved = row.copy(id = dao.insertEvent(row))
                pokes.tryEmit(Unit)
                saved
            }
        }

    /**
     * Where a weekly event was moved to in Google, or null when it's where Orbit wrote it (or gone).
     * Days off must not pull such an event back (CLASSES_SPEC §8).
     */
    suspend fun movedTo(row: OrbitEventEntity): Instant? = withContext(Dispatchers.IO) {
        backend().eventTimes(row.calendarEventId)?.begin?.takeIf { it != row.start }
    }

    /** Changes only which weeks are left out. */
    suspend fun skip(row: OrbitEventEntity, starts: List<Instant>, signature: String): Boolean = withContext(Dispatchers.IO) {
        writeLock.withLock {
            val cal = calendarFor(row) ?: return@withLock false
            if (!backend().setSkipped(cal, row.calendarEventId, starts)) return@withLock false
            db.calendar().updateEvent(row.copy(signature = signature))
            pokes.tryEmit(Unit)
            true
        }
    }

    override suspend fun update(ledgerId: Long, draft: EventDraft): Boolean = withContext(Dispatchers.IO) {
        writeLock.withLock {
            val dao = db.calendar()
            val row = dao.event(ledgerId) ?: return@withLock false
            val cal = calendarFor(row)
            if (cal == null || !backend().update(cal, row.calendarEventId, draft)) {
                forget(row)
                return@withLock false
            }
            dao.updateEvent(row.copy(title = draft.title, start = draft.start, end = draft.end, allDay = draft.allDay, colorKey = draft.colour?.key))
            pokes.tryEmit(Unit)
            true
        }
    }

    override suspend fun remove(ledgerId: Long): Boolean = withContext(Dispatchers.IO) {
        writeLock.withLock {
            val row = db.calendar().event(ledgerId) ?: return@withLock false
            backend().delete(calendarFor(row), row.calendarEventId)
            db.calendar().deleteEvent(row.id)
            pokes.tryEmit(Unit)
            true
        }
    }

    // ---------- gradual bulk removal ----------

    private val drainLock = Mutex()
    private val drainScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)

    /** Number of events still being removed (C5 shows one calm line while > 0). */
    val pendingRemovals: Flow<Int> = settings.settings.map { it.pendingRemovals.size }.distinctUntilChanged()

    /**
     * A confirmed bulk removal (Remove all, Undo of a timetable). Verified on the device: deleting 11
     * events at once makes Android park the upload ("too-many-deletions") and Google then restores
     * them. So: [BATCH] at a time, and the next pair only once the provider has purged the last one
     * (its deletion reached Google). Ledger rows stay until then, and the queue is persisted, so a
     * killed app or airplane mode simply resumes later (see [resumeRemovals]).
     */
    suspend fun removeGradually(ledgerIds: Collection<Long>) {
        if (ledgerIds.isEmpty()) return
        settings.update { it.copy(pendingRemovals = it.pendingRemovals + ledgerIds) }
        // Adding the same thing again must make a new event, not adopt one that's about to go.
        db.calendar().clearRefs(ledgerIds)
        resumeRemovals()
    }

    /** Called on app start/resume too. Safe to call often. */
    fun resumeRemovals() {
        drainScope.launch {
            drainLock.withLock {
                while (true) {
                    val pending = settings.current().pendingRemovals
                    if (pending.isEmpty()) break
                    val fake = settings.current().useFakeCalendar
                    if (!fake && !provider.canWrite()) break
                    val rows = pending.take(BATCH).mapNotNull { id -> db.calendar().event(id) }
                    val missing = pending.take(BATCH).filter { id -> rows.none { it.id == id } }
                    val b = backend()
                    rows.forEach { row -> b.delete(calendarFor(row), row.calendarEventId) }
                    // Wait for the provider to purge them (uploaded to Google). Offline: stop and resume later.
                    val ok = fake || rows.all { row -> FakeCalendar.isFakeId(row.calendarEventId) } || waitPurged(rows.map { it.calendarEventId })
                    if (!ok) break
                    rows.forEach { db.calendar().deleteEvent(it.id) }
                    val done = rows.map { it.id }.toSet() + missing
                    settings.update { it.copy(pendingRemovals = it.pendingRemovals - done) }
                    pokes.tryEmit(Unit)
                }
            }
        }
    }

    /**
     * The provider's own upload sync takes ~1–3 minutes per pass on the device. Keep waiting while
     * online; offline (or after 10 minutes) stop quietly — the queue resumes on the next start.
     */
    private suspend fun waitPurged(eventIds: List<Long>, timeoutMs: Long = 10 * 60_000): Boolean {
        val until = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < until) {
            if (eventIds.all { provider.isPurged(it) }) return true
            if (!online()) return false
            kotlinx.coroutines.delay(5_000)
        }
        return false
    }

    private fun online(): Boolean = runCatching {
        val cm = context.getSystemService(android.net.ConnectivityManager::class.java)
        cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }.getOrDefault(true)

    suspend fun removeByRef(ref: String): Boolean = db.calendar().eventByRef(ref)?.let { remove(it.id) } ?: false

    private suspend fun calendarFor(row: OrbitEventEntity): CalendarSource? = backend().calendars().firstOrNull { it.id == row.calendarId }

    // ---------- reconcile ----------

    private suspend fun reconcileThrottled() {
        val now = System.currentTimeMillis()
        if (now - lastReconcile < 2_000) return
        lastReconcile = now
        reconcile()
    }

    /** Events deleted in Google lose their ledger row (never recreated); moved ones are followed. */
    suspend fun reconcile() = withContext(Dispatchers.IO) {
        reconcileLock.withLock {
            val now = settings.current()
            val fake = now.useFakeCalendar
            if (!fake && !provider.canRead()) return@withLock
            val b = backend()
            val horizon = Instant.now().minusSeconds(2 * 86_400)
            val rows = db.calendar().eventsOnce().filter { row ->
                (row.source in WEEKLY || row.end >= horizon) &&
                    // Rows from the other backend (fake vs real) are left alone.
                    FakeCalendar.isFakeId(row.calendarEventId) == fake &&
                    // Rows in a bulk removal are handled by the removal queue.
                    row.id !in now.pendingRemovals
            }
            if (rows.isEmpty()) return@withLock
            // One question for all of them; no answer means "leave everything as it is".
            val times = b.eventTimes(rows.map { it.calendarEventId }) ?: return@withLock
            // No calendars at all means the question failed, not that they're gone.
            val cals = b.calendars().map { it.id }.toSet().ifEmpty { null }
            for (row in rows) {
                val t = times[row.calendarEventId]
                if (row.source == EventSource.RHYTHM) {
                    followSession(row, t, cals)
                } else if (t == null) {
                    forget(row)
                } else if (row.source !in WEEKLY && (t.begin != row.start || t.end != row.end)) {
                    db.calendar().updateEvent(row.copy(start = t.begin, end = t.end))
                    if (row.source == EventSource.BIG3) db.tasks().byCalendarEventId(row.calendarEventId)?.let { task ->
                        db.tasks().update(task.copy(scheduledStart = t.begin, scheduledEnd = t.end))
                    }
                }
            }
        }
    }

    /** A session goes where its event went (ORBIT_4_SPEC §9). Nothing is taken for "deleted in Google" unless that's certain. */
    private suspend fun followSession(seen: OrbitEventEntity, t: EventTimes?, calendars: Set<Long>?) {
        // Orbit may have moved or removed it since [seen] was read: then this answer is an old one.
        val row = db.calendar().event(seen.id) ?: return
        val removing = row.sourceRef == null || row.id in settings.current().pendingRemovals || row.start != seen.start || row.end != seen.end
        val session = row.sourceRef?.removePrefix(WeekRepository.REF)?.toLongOrNull()?.let { db.week().session(it) }
        fun local(a: Instant, b: Instant) = clock.toLocal(a) to clock.toLocal(b)
        when (val f = SessionFollow.of(calendars?.contains(row.calendarId), removing, local(row.start, row.end), t?.let { local(it.begin, it.end) }, clock.dayClock())) {
            SessionFollow.Keep -> Unit
            SessionFollow.Unlink -> db.calendar().deleteEvent(row.id)
            SessionFollow.Remove -> { db.calendar().deleteEvent(row.id); session?.let { db.week().deleteSession(it) } }
            is SessionFollow.Move -> {
                db.calendar().updateEvent(row.copy(start = t!!.begin, end = t.end))
                session?.let { db.week().updateSession(it.copy(date = f.date, start = f.start, minutes = f.minutes)) }
            }
        }
    }

    /** Drop the ledger row and unlink whatever pointed at it. Quietly. */
    private suspend fun forget(row: OrbitEventEntity) {
        db.calendar().deleteEvent(row.id)
        db.tasks().byCalendarEventId(row.calendarEventId)?.let {
            db.tasks().update(it.copy(calendarEventId = null, scheduledStart = null, scheduledEnd = null))
        }
        db.dump().byCalendarEventId(row.calendarEventId)?.let { db.dump().update(it.copy(calendarEventId = null)) }
    }

    fun zone(): ZoneId = clock.zone()

    companion object {
        const val ORBIT_NAME = "Orbit"
        /** Repeating events: their row says where the series starts, so a date in the past isn't "over". */
        private val WEEKLY = setOf(EventSource.TIMETABLE, EventSource.STUDY)
        /** Events removed per pass during a bulk removal (single deletes are proven to sync). */
        const val BATCH = 2
    }
}

/** Convenience: no fake/permission plumbing needed by callers that just want "is there a write target". */
fun CalendarState?.writable(): Boolean = this?.canWrite == true
