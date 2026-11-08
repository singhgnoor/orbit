package com.gurnoor.orbit.domain

import java.time.Duration
import java.time.LocalDateTime
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.roundToInt

/** docs/notes/e-sleep-dial-math.md. 00:00 at 12 o'clock, clockwise, screen coordinates (y down). */
object DialMath {
    const val SNAP = 5
    const val MIN_SLEEP = 60L
    const val MAX_SLEEP = 16 * 60L

    enum class Handle { BED, WAKE }

    /** Touch offset from the centre → minute of day, snapped to 5. */
    fun minuteAt(dx: Float, dy: Float): Int {
        val angle = atan2(dy.toDouble(), dx.toDouble())
        val twoPi = 2 * PI
        val norm = ((angle + PI / 2) % twoPi + twoPi) % twoPi
        val m = (norm / twoPi * 1440 / SNAP).roundToInt() * SNAP
        return m % 1440
    }

    /** Angle (radians, screen coords) for a minute of day. */
    fun angleOf(minuteOfDay: Double): Double = minuteOfDay / 1440.0 * 2 * PI - PI / 2

    /** Signed shortest delta between two minutes of day, in −720..719. */
    fun shortestDelta(from: Int, to: Int): Int = ((to - from + 720) % 1440 + 1440) % 1440 - 720

    fun minuteOfDay(t: LocalDateTime): Int = t.hour * 60 + t.minute

    data class Night(val bed: LocalDateTime, val wake: LocalDateTime) {
        val minutes: Long get() = Duration.between(bed, wake).toMinutes()
    }

    /**
     * Moves [handle] to [targetMinute] along the shortest way round. If that would leave the night
     * outside 1–16 h, the dragged handle stops at the limit; the other handle never moves.
     */
    fun drag(n: Night, handle: Handle, targetMinute: Int): Night {
        val current = if (handle == Handle.BED) n.bed else n.wake
        val d = shortestDelta(minuteOfDay(current), targetMinute).toLong()
        if (d == 0L) return n
        return when (handle) {
            Handle.BED -> {
                val bed = n.bed.plusMinutes(d)
                val len = Duration.between(bed, n.wake).toMinutes()
                n.copy(bed = n.wake.minusMinutes(len.coerceIn(MIN_SLEEP, MAX_SLEEP)))
            }
            Handle.WAKE -> {
                val wake = n.wake.plusMinutes(d)
                val len = Duration.between(n.bed, wake).toMinutes()
                n.copy(wake = n.bed.plusMinutes(len.coerceIn(MIN_SLEEP, MAX_SLEEP)))
            }
        }
    }

    /** The accessibility "+5 min" / "−5 min" actions use the same clamp path. */
    fun nudge(n: Night, handle: Handle, minutes: Int): Night {
        val current = if (handle == Handle.BED) n.bed else n.wake
        return drag(n, handle, ((minuteOfDay(current) + minutes) % 1440 + 1440) % 1440)
    }

    /** 15-minute boundary crossed between two minutes (for the CLOCK_TICK haptic). */
    fun crossedQuarter(from: Int, to: Int): Boolean = from / 15 != to / 15
}
