package com.gurnoor.orbit.domain

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** DAILY_LOG_SPEC §5.6. */
object LogModes {
    const val MORNING_UNTIL = 12 * 60
    const val EVENING_FROM = 17 * 60

    /**
     * Times between midnight and the day boundary (00:00–03:59) still belong to last evening,
     * so they read as EVENING (spec gap: §5.6 is written in clock time only).
     */
    fun mode(
        time: LocalTime,
        sleepConfirmed: Boolean,
        morningUntil: Int = MORNING_UNTIL,
        eveningFrom: Int = EVENING_FROM,
        dayStartMinutes: Int = DayClock.DEFAULT_DAY_START,
    ): LogMode {
        val m = time.hour * 60 + time.minute
        return when {
            m < dayStartMinutes -> LogMode.EVENING
            m >= eveningFrom -> LogMode.EVENING
            m < morningUntil && !sleepConfirmed -> LogMode.MORNING
            else -> LogMode.DAY
        }
    }
}

/** DAILY_LOG_SPEC §5.7. One +10 per day covers both the 09 reflection and the seal. */
object SealRules {
    fun xpKey(date: LocalDate) = XpRules.reflectionKey(date)

    /** Idempotent: an already sealed day keeps its first seal time. */
    fun seal(sealedAt: LocalDateTime?, now: LocalDateTime): LocalDateTime = sealedAt ?: now

    /** Reversible until the day ends at the boundary. */
    fun canUnseal(date: LocalDate, now: LocalDateTime, dayClock: DayClock): Boolean = now.isBefore(dayClock.endOf(date))
}

/**
 * Gentle progress for the log — only ever adds. A "constellation" forms for every 7 logged days
 * in a month (not consecutive: gaps never matter). See LM2 report.
 */
object SkyRules {
    const val STARS_PER_CONSTELLATION = 7

    fun constellations(loggedDaysThisMonth: Int): Int = loggedDaysThisMonth / STARS_PER_CONSTELLATION

    /** Stars still needed for the next one, shown as a calm "N more stars". */
    fun toNext(loggedDaysThisMonth: Int): Int = STARS_PER_CONSTELLATION - loggedDaysThisMonth % STARS_PER_CONSTELLATION
}
