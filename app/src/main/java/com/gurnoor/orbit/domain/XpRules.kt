package com.gurnoor.orbit.domain

import java.time.LocalDate
import kotlin.math.max

/**
 * XP only ever goes up. The only removal is un-completing a task, which deletes that task's own
 * award event. Lifetime XP and level never decrease; treats spend from *spendable* XP.
 */
object XpRules {
    /** Before Orbit 3 a Big 3 task gave 30 and any other 10; awards already earned never change. */
    const val BIG_THREE_TASK = 30
    const val OTHER_TASK = 10
    // Orbit 3 (§4.4): XP follows size, not slot.
    const val QUICK_TASK = 10
    const val MEDIUM_TASK = 20
    const val DEEP_TASK = 40
    const val PLAN_SET = 50
    const val HABIT_CHECK_IN = 15
    const val REFLECTION = 10
    /** Looking back at a decision (3.1). Making one, or saying yes to something, gives nothing. */
    const val DECISION_REVIEW = 10

    fun taskAward(size: TaskSize): Int = when (size) {
        TaskSize.QUICK -> QUICK_TASK
        TaskSize.MEDIUM -> MEDIUM_TASK
        TaskSize.DEEP -> DEEP_TASK
    }

    // Keys make awards idempotent: inserting the same key twice is a no-op.
    fun taskKey(taskId: Long) = "task:$taskId"
    fun planKey(planDate: LocalDate) = "plan:$planDate"
    fun habitKey(habitId: Long, date: LocalDate) = "habit:$habitId:$date"
    fun reflectionKey(date: LocalDate) = "reflection:$date"
    fun decisionKey(id: Long) = "decision:$id"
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
