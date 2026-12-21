package com.gurnoor.orbit.data

import android.content.Context
import com.gurnoor.orbit.domain.DayClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * The single source of "now". Applies the debug day offset ("Simulate next day") and the
 * configurable day boundary. Values are cached from DataStore so UI code can read them
 * synchronously; background entry points call [refresh] first.
 */
class AppClock(private val settings: SettingsStore) {
    @Volatile private var dayOffset: Int = 0
    @Volatile private var dayStartMinutes: Int = DayClock.DEFAULT_DAY_START
    @Volatile private var timeOfDay: Int? = null

    fun now(): LocalDateTime {
        val real = LocalDateTime.now().plusDays(dayOffset.toLong())
        val t = timeOfDay ?: return real
        // Debug only: same calendar date, pretend time of day (seconds keep ticking for the now line).
        return real.toLocalDate().atTime(t / 60, t % 60, real.second)
    }
    fun zone(): ZoneId = ZoneId.systemDefault()
    fun instant(): Instant = toInstant(now())
    fun toInstant(t: LocalDateTime): Instant = t.atZone(zone()).toInstant()
    fun toLocal(i: Instant): LocalDateTime = LocalDateTime.ofInstant(i, zone())
    fun dayClock(): DayClock = DayClock(dayStartMinutes)
    fun today(): LocalDate = dayClock().today(now())
    fun tomorrow(): LocalDate = dayClock().tomorrow(now())

    fun apply(s: Settings) {
        dayOffset = s.debugDayOffset
        dayStartMinutes = s.dayStartMinutes
        timeOfDay = if (com.gurnoor.orbit.BuildConfig.DEBUG) s.debugTimeOfDay else null
    }

    suspend fun refresh() = apply(settings.current())
}

/** Manual dependency container — one per process, created in [com.gurnoor.orbit.OrbitApp]. */
class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
    /** Long-lived scope for fire-and-forget writes that must outlive a screen. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val settings = SettingsStore(appContext)
    val clock = AppClock(settings)
    val db: OrbitDatabase by lazy { OrbitDatabase.build(appContext) }

    val xp by lazy { XpRepository(db, clock) }
    val log by lazy { LogRepository(db, clock, xp) }
    val health by lazy { HealthSource(appContext, clock) }
    val sleepSources by lazy { SleepSources(appContext, clock).also { src -> src.healthSession = { health.lastSleep() } } }
    val autoSync by lazy { AutoAnchorSync(this) }
    val plans by lazy { PlanRepository(db, clock, xp, settings, log) }
    val drops by lazy { DropRepository(db, clock, xp) }
    val tasks by lazy { TaskRepository(db, clock, xp, drops) }
    val dump by lazy { DumpRepository(db, clock) }
    val notes by lazy { NoteRepository(db, clock) }
    val habits by lazy { HabitRepository(db, clock, xp) }
    val treats by lazy { TreatRepository(db, clock) }
    val calendar by lazy { CalendarRepository(appContext, settings) }
    val fakeCalendar by lazy { FakeCalendar(appContext) }
    /** Calendar addendum: reading a day, writing to the Orbit calendar (DayReader + CalendarWriter). */
    val calendarService by lazy { CalendarService(appContext, settings, db, clock, fakeCalendar) }
    val contests by lazy { ContestRepository(db, settings) }
    val dumpCalendar by lazy { DumpCalendar(this) }
    val timetable by lazy { TimetableRepository(this) }
    /** Local encrypted backup (ORBIT_3_SPEC §3.3). Each database registers itself here. */
    val backup by lazy {
        com.gurnoor.orbit.backup.BackupManager(this).also { b ->
            b.databases += com.gurnoor.orbit.backup.BackupDb("orbit.db", { appContext.getDatabasePath("orbit.db") }, { db.openHelper.writableDatabase })
        }
    }

    init {
        // Keep the clock's cached offset/boundary in sync with Settings.
        scope.launch { settings.settings.collect { clock.apply(it) } }
    }

    /** Runs the quiet 04:00 rollover. Safe to call often. */
    suspend fun rollover() {
        clock.refresh()
        tasks.rollover(clock.today())
    }

    suspend fun ensureClock() {
        clock.apply(settings.settings.first())
    }
}
