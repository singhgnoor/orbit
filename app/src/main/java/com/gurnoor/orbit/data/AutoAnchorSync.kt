package com.gurnoor.orbit.data

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.gurnoor.orbit.BuildConfig
import com.gurnoor.orbit.container
import com.gurnoor.orbit.domain.AutoRules
import com.gurnoor.orbit.domain.CodeforcesCounter
import com.gurnoor.orbit.domain.HabitKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.util.concurrent.TimeUnit

/** The second allowed network call (after Notion): Codeforces' public user.status. Fails silently. */
object CodeforcesFetcher {
    /** Debug only: the handle "orbit-demo" returns 3 accepted problems without touching the network. */
    const val DEMO_HANDLE = "orbit-demo"

    suspend fun acceptedToday(handle: String, day: LocalDate, clock: AppClock): Int? {
        if (handle.isBlank()) return null
        if (BuildConfig.DEBUG && handle == DEMO_HANDLE) return 3
        val json = withContext(Dispatchers.IO) {
            runCatching {
                val conn = URL(CodeforcesCounter.url(URLEncoder.encode(handle.trim(), "UTF-8"))).openConnection() as HttpURLConnection
                conn.connectTimeout = 8_000
                conn.readTimeout = 8_000
                try {
                    if (conn.responseCode != 200) null else conn.inputStream.bufferedReader().use { it.readText() }
                } finally { conn.disconnect() }
            }.getOrNull()
        } ?: return null
        return CodeforcesCounter.count(json, day, clock.dayClock(), clock.zone())
    }
}

/**
 * Fills AUTO rows for today's anchors (docs/notes/f-anchor-merge.md). Auto only adds: values go
 * through [HabitRepository.applyAuto], which keeps the max and respects "Undo for today".
 * Anything unavailable (no permission, offline, no handle) is simply skipped.
 */
class AutoAnchorSync(private val c: AppContainer) {
    private val lock = Mutex()

    suspend fun run() = lock.withLock {
        c.clock.refresh()
        val db = c.db
        val today = c.clock.today()
        val now = c.clock.now()
        val dc = c.clock.dayClock()
        val s = c.settings.current()
        val habits = db.habits().activeOnce().filter { it.kind.isAuto }
        if (habits.isEmpty()) return@withLock
        val needsScreen = habits.any { it.kind == HabitKind.AUTO_NO_PHONE_MORNING || it.kind == HabitKind.AUTO_SCREEN_OFF }
        val interactive = if (needsScreen) c.sleepSources.interactiveBetween(today.minusDays(1).atTime(0, 0), now) else emptyList()

        for (h in habits) {
            val v: Pair<LocalDate, Int>? = runCatching {
                when (h.kind) {
                    HabitKind.AUTO_CODEFORCES -> CodeforcesFetcher.acceptedToday(s.codeforcesHandle, today, c.clock)?.let { today to it }
                    HabitKind.AUTO_PLAN -> today to AutoRules.plan(db.plans().planOnce(today.plusDays(1))?.setAt, today, dc)
                    HabitKind.AUTO_DUMP_CLEARED -> today to AutoRules.dumpCleared(
                        now, db.dump().untriagedCount(), db.dump().createdBetween(dc.startOf(today), dc.endOf(today)), s.logEveningFrom, s.dayStartMinutes,
                    )
                    HabitKind.AUTO_STEPS -> AutoRules.steps(c.health.steps(today))?.let { today to it }
                    HabitKind.AUTO_NO_PHONE_MORNING -> {
                        val wake = db.log().sleepOnce(today)?.takeIf { it.confirmedAt != null }?.let { c.clock.toLocal(it.wakeAt) }
                        AutoRules.noPhoneMorning(wake, h.unit?.toIntOrNull() ?: 30, interactive, now)?.let { today to it }
                    }
                    HabitKind.AUTO_SCREEN_OFF -> {
                        // Judged once yesterday has ended; it lands on yesterday's anchor.
                        val target = h.unit?.let { runCatching { LocalTime.parse(it) }.getOrNull() } ?: LocalTime.of(0, 30)
                        val y = today.minusDays(1)
                        AutoRules.screenOff(y, target, interactive, now, dc)?.let { y to it }
                    }
                    HabitKind.AUTO_FOCUS_BLOCK -> if (!c.calendar.hasPermission()) null else today to AutoRules.focusBlock(
                        c.calendar.events(dc.startOf(today), dc.endOf(today), c.calendarService.visibleIds().map { it.toString() }.toSet())
                            .filter { !it.allDay }
                            .map { it.title to Duration.between(it.begin, it.end).toMinutes() },
                    )
                    HabitKind.AUTO_MOOD_NOTE -> today to AutoRules.moodNote(db.log().moodOnce(today)?.note)
                    HabitKind.MANUAL -> null
                }
            }.getOrNull()
            if (v != null && v.second > 0) c.habits.applyAuto(h, v.first, v.second)
        }
    }

    companion object {
        private const val WORK = "orbit-auto-anchors"

        /** Hourly, when online (Codeforces). Other sources also refresh whenever Log opens. */
        fun schedule(context: Context) {
            val req = PeriodicWorkRequestBuilder<AutoAnchorWorker>(1, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).setRequiresBatteryNotLow(true).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, req)
        }
    }
}

class AutoAnchorWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        runCatching { applicationContext.container.autoSync.run() }
        // CALENDAR_SPEC 5.9: contests ride on the same hourly, network-constrained worker.
        // Only for someone who can see them (they show as calendar suggestions), and a few times a day is plenty.
        val c = applicationContext.container
        if (c.calendarService.access.value.write) runCatching { c.contests.refreshIfOlderThan(java.time.Duration.ofHours(6)) }
        return Result.success()
    }
}
