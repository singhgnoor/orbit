package com.gurnoor.orbit.wellbeing

import com.gurnoor.orbit.wellbeing.CheckInPolicy.Decision
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

class CheckInPolicyTest {
    private val zone = ZoneOffset.UTC
    private val cfg = CheckInPolicy.Config()
    private fun at(h: Int, m: Int = 0, s: Int = 0, day: Int = 10) = LocalDateTime.of(2026, 11, day, h, m, s).toInstant(zone).toEpochMilli()
    private val min = 60_000L
    private fun cur(start: Long, activeMs: Long, inFront: Boolean = true, checkIn: Boolean = true) =
        CheckInPolicy.Current("com.example.feed", checkIn, start, activeMs, inFront)

    @Test fun at14m59sItWaitsAndAt15ItPosts() {
        val start = at(14)
        val waiting = CheckInPolicy.decide(at(14, 14, 59), cur(start, 14 * min + 59_000), emptyList(), cfg, zone)
        assertEquals(Decision.WaitUntil(at(14, 15)), waiting)
        assertEquals(Decision.Post(silent = false), CheckInPolicy.decide(at(14, 15), cur(start, 15 * min), emptyList(), cfg, zone))
    }

    @Test fun onlyOncePerStretch() {
        val start = at(14)
        val past = listOf(CheckInPolicy.Past(at(14, 15), start))
        assertEquals(Decision.Nothing, CheckInPolicy.decide(at(14, 40), cur(start, 40 * min), past, cfg, zone))
    }

    @Test fun fortyFiveMinutesBetweenCheckIns() {
        val past = listOf(CheckInPolicy.Past(at(14, 15), at(14)))
        val d = CheckInPolicy.decide(at(14, 40), cur(at(14, 25), 15 * min), past, cfg, zone)
        assertEquals(Decision.WaitUntil(at(15, 0)), d)
        assertEquals(Decision.Post(false), CheckInPolicy.decide(at(15, 0), cur(at(14, 25), 35 * min), past, cfg, zone))
    }

    @Test fun atMostFourADay() {
        val past = listOf(at(8), at(10), at(12), at(14)).map { CheckInPolicy.Past(it, it - 15 * min) }
        assertEquals(Decision.Nothing, CheckInPolicy.decide(at(18), cur(at(17, 45), 15 * min), past, cfg, zone))
        // The next day (after 04:00) starts fresh.
        assertEquals(Decision.Post(false), CheckInPolicy.decide(at(9, day = 11), cur(at(8, 45, day = 11), 15 * min), past, cfg, zone))
    }

    @Test fun quietHoursAllowOneSilentCheckInANight() {
        val first = CheckInPolicy.decide(at(23), cur(at(22, 45), 15 * min), emptyList(), cfg, zone)
        assertEquals(Decision.Post(silent = true), first)
        val past = listOf(CheckInPolicy.Past(at(23), at(22, 45)))
        // After midnight is the same night.
        assertEquals(Decision.Nothing, CheckInPolicy.decide(at(1, day = 11), cur(at(0, 30, day = 11), 30 * min), past, cfg, zone))
        // Morning, out of quiet hours: allowed again.
        assertEquals(Decision.Post(false), CheckInPolicy.decide(at(8, day = 11), cur(at(7, 45, day = 11), 15 * min), past, cfg, zone))
    }

    @Test fun leftTheAppMeansNothing() {
        assertEquals(Decision.Nothing, CheckInPolicy.decide(at(14, 15), cur(at(14), 15 * min, inFront = false), emptyList(), cfg, zone))
    }

    @Test fun notACheckInAppMeansNothing() {
        assertEquals(Decision.Nothing, CheckInPolicy.decide(at(14, 15), cur(at(14), 15 * min, checkIn = false), emptyList(), cfg, zone))
        assertEquals(Decision.Nothing, CheckInPolicy.decide(at(14, 15), null, emptyList(), cfg, zone))
    }

    @Test fun limitIsAdjustableBetween10And60() {
        val c = cfg.copy(limitMinutes = 30)
        assertEquals(Decision.WaitUntil(at(14, 30)), CheckInPolicy.decide(at(14, 15), cur(at(14), 15 * min), emptyList(), c, zone))
        val tooLow = cfg.copy(limitMinutes = 2)
        assertEquals(Decision.WaitUntil(at(14, 10)), CheckInPolicy.decide(at(14, 5), cur(at(14), 5 * min), emptyList(), tooLow, zone))
    }
}
