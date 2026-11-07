package com.gurnoor.orbit.domain

import java.time.LocalDate
import kotlin.math.max

/**
 * XP only ever goes up. The only removal is un-completing a task, which deletes that task's own
 * award event. Lifetime XP and level never decrease; treats spend from *spendable* XP.
 */
object XpRules {
    const val BIG_THREE_TASK = 30
    const val OTHER_TASK = 10
    const val PLAN_SET = 50
    const val HABIT_CHECK_IN = 15
    const val REFLECTION = 10

    fun taskAward(slot: Int?): Int = if (slot != null) BIG_THREE_TASK else OTHER_TASK

    // Keys make awards idempotent: inserting the same key twice is a no-op.
    fun taskKey(taskId: Long) = "task:$taskId"
    fun planKey(planDate: LocalDate) = "plan:$planDate"
    fun habitKey(habitId: Long, date: LocalDate) = "habit:$habitId:$date"
    fun reflectionKey(date: LocalDate) = "reflection:$date"
    fun dropKey(date: LocalDate) = "drop:$date"

    /** Threshold for level L: 25·L·(L−0.5). Lv8 = 1,500; 1,240 XP sits in Lv7. Level 1 starts at 0. */
    fun threshold(level: Int): Int = if (level <= 1) 0 else (25.0 * level * (level - 0.5)).toInt()

    fun level(xp: Int): Int {
        var l = 1
        while (threshold(l + 1) <= max(0, xp)) l++
        return l
    }

    data class LevelProgress(val level: Int, val nextLevel: Int, val nextThreshold: Int, val fraction: Float)

    /** The hero bar shows lifetime XP against the next threshold ("Lv8 @ 1,500"), like the mockup. */
    fun progress(xp: Int): LevelProgress {
        val l = level(xp)
        val next = threshold(l + 1)
        return LevelProgress(l, l + 1, next, (xp.toFloat() / next).coerceIn(0f, 1f))
    }

    fun spendable(lifetime: Int, redeemed: Int): Int = max(0, lifetime - redeemed)
}
