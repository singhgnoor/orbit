package com.gurnoor.orbit.domain

/** Daily log enums (DAILY_LOG_SPEC §4). Stored by name in Room. */

enum class HabitKind {
    MANUAL, AUTO_CODEFORCES, AUTO_PLAN, AUTO_DUMP_CLEARED, AUTO_STEPS, AUTO_NO_PHONE_MORNING, AUTO_SCREEN_OFF, AUTO_FOCUS_BLOCK,

    /** "One line": the mood note was written (spec gap: the L4 frame shows it as auto). */
    AUTO_MOOD_NOTE;

    val isAuto: Boolean get() = this != MANUAL
}

enum class Moment { MORNING, EVENING, ANY }

enum class CheckSource { MANUAL, AUTO }

enum class Mood {
    HAPPY, CALM, OKAY, SAD, DRAINED;

    companion object {
        /** The 09 wind-down chips write moods: Heavy → Drained, Okay → Okay, Good → Happy. */
        fun fromFeeling(f: Feeling): Mood = when (f) {
            Feeling.HEAVY -> DRAINED
            Feeling.OKAY -> OKAY
            Feeling.GOOD -> HAPPY
        }

        /** The reverse, so 09 can show the mood L1 picked. Calm reads as Good, Sad as Heavy. */
        fun toFeeling(m: Mood): Feeling = when (m) {
            HAPPY, CALM -> Feeling.GOOD
            OKAY -> Feeling.OKAY
            SAD, DRAINED -> Feeling.HEAVY
        }
    }
}

enum class SleepSource { HEALTH_CONNECT, SCREEN_GUESS, MANUAL }

enum class LogMode { MORNING, EVENING, DAY }
