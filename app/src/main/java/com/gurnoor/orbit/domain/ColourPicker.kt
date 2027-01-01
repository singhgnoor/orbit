package com.gurnoor.orbit.domain

/**
 * The reminder Orbit writes with an event (CALENDAR_SPEC 5.6). Verified on the device
 * (2026-11-09, docs/notes/g-calendar-writes.md): Google does NOT apply the calendar's default
 * notification to events written from the phone, so Orbit writes one Reminders row itself.
 * Calm choices: no reminder for all-day markers or for a weekly rhythm's sessions (ORBIT_4_SPEC §2.10). Classes have their own setting (CLASSES_SPEC §3), off by default.
 */
object ReminderRule {
    const val EXAM_MINUTES = 30

    fun minutes(allDay: Boolean, isExam: Boolean, source: EventSource, fallbackMinutes: Int): Int? = when {
        allDay || source == EventSource.TIMETABLE || source == EventSource.RHYTHM -> null
        isExam -> EXAM_MINUTES
        else -> fallbackMinutes
    }
}

/** Words → colour (CALENDAR_SPEC 5.3). Red (Tomato) is never offered. */
object ColourPicker {

    val DEFAULTS: Map<ColorKind, CalColour> = mapOf(
        ColorKind.FOCUS to CalColour.SAGE,
        ColorKind.EXAM to CalColour.BANANA,
        ColorKind.CONTEST to CalColour.GRAPE,
        ColorKind.CLASS to CalColour.BLUEBERRY,
        ColorKind.PEOPLE to CalColour.PEACOCK,
        ColorKind.PERSONAL to CalColour.LAVENDER,
        ColorKind.DEADLINE to CalColour.GRAPHITE,
    )

    /** The user's map wins; anything unknown falls back to the default. */
    fun colourFor(kind: ColorKind, userMap: Map<ColorKind, String> = emptyMap()): CalColour =
        CalColour.ofKey(userMap[kind]) ?: DEFAULTS.getValue(kind)

    /** Big 3 blocks are always FOCUS. */
    fun big3(userMap: Map<ColorKind, String> = emptyMap()): CalColour = colourFor(ColorKind.FOCUS, userMap)

    /** A block's colour: the one picked for it on Shape, else the usual block colour. */
    fun block(picked: String?, userMap: Map<ColorKind, String> = emptyMap()): CalColour = CalColour.ofKey(picked) ?: big3(userMap)

    /**
     * The colour key to write, or null when the account has no matching event colour
     * (then the calendar's own colour shows).
     */
    fun keyToWrite(colour: CalColour, accountKeys: Set<String>): String? = colour.key.takeIf { it in accountKeys }

    /** What a ColorKind is called in a caption reason ("Banana — it reads like an exam"). */
    fun kindFor(colour: CalColour, userMap: Map<ColorKind, String> = emptyMap()): ColorKind? =
        ColorKind.entries.firstOrNull { colourFor(it, userMap) == colour }
}
