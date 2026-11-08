package com.gurnoor.orbit.domain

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

    /**
     * The colour key to write, or null when the account has no matching event colour
     * (then the calendar's own colour shows).
     */
    fun keyToWrite(colour: CalColour, accountKeys: Set<String>): String? = colour.key.takeIf { it in accountKeys }

    /** What a ColorKind is called in a caption reason ("Banana — it reads like an exam"). */
    fun kindFor(colour: CalColour, userMap: Map<ColorKind, String> = emptyMap()): ColorKind? =
        ColorKind.entries.firstOrNull { colourFor(it, userMap) == colour }
}
