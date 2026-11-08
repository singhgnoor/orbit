package com.gurnoor.orbit.data

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process
import com.gurnoor.orbit.domain.Night
import com.gurnoor.orbit.domain.SleepGuesser
import java.time.LocalDateTime

/**
 * Feeds [SleepGuesser] from the phone (docs/notes/d-sleep-guessing.md). Every reader returns
 * "nothing" when its permission is missing — never an error.
 */
class SleepSources(private val context: Context, private val clock: AppClock) {

    fun hasUsageAccess(): Boolean = runCatching {
        val ops = context.getSystemService(AppOpsManager::class.java)
        ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName) == AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)

    /** SCREEN_INTERACTIVE (15) / SCREEN_NON_INTERACTIVE (16) between [from] and [to]. */
    fun screenEvents(from: LocalDateTime, to: LocalDateTime): List<SleepGuesser.ScreenEvent> {
        if (!hasUsageAccess()) return emptyList()
        return runCatching {
            val usm = context.getSystemService(UsageStatsManager::class.java)
            val events = usm.queryEvents(clock.toInstant(from).toEpochMilli(), clock.toInstant(to).toEpochMilli())
            val out = mutableListOf<SleepGuesser.ScreenEvent>()
            val e = UsageEvents.Event()
            while (events.hasNextEvent()) {
                events.getNextEvent(e)
                when (e.eventType) {
                    UsageEvents.Event.SCREEN_INTERACTIVE -> out += SleepGuesser.ScreenEvent(toLocal(e.timeStamp), true)
                    UsageEvents.Event.SCREEN_NON_INTERACTIVE -> out += SleepGuesser.ScreenEvent(toLocal(e.timeStamp), false)
                }
            }
            out
        }.getOrDefault(emptyList())
    }

    /** Interactive moments only (for the no-phone-morning and screen-off anchors). */
    fun interactiveBetween(from: LocalDateTime, to: LocalDateTime): List<LocalDateTime> =
        screenEvents(from, to).filter { it.interactive }.map { it.at }

    private fun toLocal(ms: Long) = clock.toLocal(java.time.Instant.ofEpochMilli(ms))

    /** Health Connect is wired in LM4 ([HealthSource]); until then there is no session. */
    var healthSession: suspend () -> Night? = { null }

    /** Makes (or keeps) today's guess. Confirmed nights are never touched. */
    suspend fun ensureGuess(log: LogRepository) {
        val now = clock.now()
        val today = clock.today()
        if (log.sleepOnce(today)?.confirmedAt != null) return
        val from = today.minusDays(1).atTime(18, 0)
        val last = log.confirmedBefore(today.plusDays(1), 1).firstOrNull()
        val lastTimes = last?.let { clock.toLocal(it.bedAt).toLocalTime() to clock.toLocal(it.wakeAt).toLocalTime() }
        val guess = SleepGuesser.guess(now, clock.dayClock(), runCatching { healthSession() }.getOrNull(), screenEvents(from, now), lastTimes)
        // A guess whose wake is still ahead (fallback before 07:30) is fine: it's a prefill.
        log.saveGuess(guess)
    }
}
