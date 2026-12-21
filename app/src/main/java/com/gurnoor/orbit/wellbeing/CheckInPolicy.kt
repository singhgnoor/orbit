package com.gurnoor.orbit.wellbeing

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Decides whether to ask "Chatting, or drifting?" (ORBIT_3_SPEC §8.5, docs/notes/o-check-in-timing.md).
 * Pure: given now, the current stretch, earlier check-ins and settings → post, wait, or nothing.
 */
object CheckInPolicy {
    const val SPACING_MS = 45 * 60_000L
    const val MAX_PER_DAY = 4

    data class Config(
        val limitMinutes: Int = 15,
        val quietStartMinutes: Int = 22 * 60,
        val quietEndMinutes: Int = 7 * 60 + 30,
        val dayStartMinutes: Int = 4 * 60,
        /** Orbit dev only: a shorter limit for timing tests. Never set in the real app. */
        val testLimitMs: Long? = null,
    )

    /** The app in front now and its stretch. */
    data class Current(val pkg: String, val isCheckInApp: Boolean, val stretchStart: Long, val activeMs: Long, val inFrontNow: Boolean)

    data class Past(val askedAt: Long, val sessionStart: Long)

    sealed interface Decision {
        data class Post(val silent: Boolean) : Decision
        data class WaitUntil(val at: Long) : Decision
        data object Nothing : Decision
    }

    fun decide(now: Long, current: Current?, past: List<Past>, cfg: Config, zone: ZoneId): Decision {
        if (current == null || !current.isCheckInApp || !current.inFrontNow) return Decision.Nothing
        // Once per stretch, never repeated or escalated.
        if (past.any { it.sessionStart == current.stretchStart }) return Decision.Nothing
        val limitMs = cfg.testLimitMs ?: (cfg.limitMinutes.coerceIn(10, 60) * 60_000L)
        if (current.activeMs < limitMs) return Decision.WaitUntil(now + (limitMs - current.activeMs))

        // Dev timing spike: measure the alarm, not the spacing rules (those are unit tested).
        if (cfg.testLimitMs != null) return Decision.Post(silent = false)
        val quiet = inQuiet(now, cfg, zone)
        if (quiet && past.any { inSameQuietNight(it.askedAt, now, cfg, zone) }) return Decision.Nothing
        if (past.count { dayOf(it.askedAt, cfg, zone) == dayOf(now, cfg, zone) } >= MAX_PER_DAY) return Decision.Nothing
        val last = past.maxOfOrNull { it.askedAt }
        if (last != null && now - last < SPACING_MS) return Decision.WaitUntil(last + SPACING_MS)
        return Decision.Post(silent = quiet)
    }

    private fun minuteOfDay(ms: Long, zone: ZoneId): Int = Instant.ofEpochMilli(ms).atZone(zone).toLocalTime().let { it.hour * 60 + it.minute }

    fun inQuiet(ms: Long, cfg: Config, zone: ZoneId): Boolean {
        val m = minuteOfDay(ms, zone)
        return if (cfg.quietStartMinutes <= cfg.quietEndMinutes) m in cfg.quietStartMinutes until cfg.quietEndMinutes
        else m >= cfg.quietStartMinutes || m < cfg.quietEndMinutes
    }

    /** The night a quiet moment belongs to: the date its quiet window started on. */
    private fun quietNight(ms: Long, cfg: Config, zone: ZoneId): LocalDate {
        val t = Instant.ofEpochMilli(ms).atZone(zone)
        val m = t.hour * 60 + t.minute
        return if (cfg.quietStartMinutes > cfg.quietEndMinutes && m < cfg.quietEndMinutes) t.toLocalDate().minusDays(1) else t.toLocalDate()
    }

    private fun inSameQuietNight(a: Long, b: Long, cfg: Config, zone: ZoneId) =
        inQuiet(a, cfg, zone) && quietNight(a, cfg, zone) == quietNight(b, cfg, zone)

    fun dayOf(ms: Long, cfg: Config, zone: ZoneId): LocalDate =
        Instant.ofEpochMilli(ms).atZone(zone).minusMinutes(cfg.dayStartMinutes.toLong()).toLocalDate()
}
