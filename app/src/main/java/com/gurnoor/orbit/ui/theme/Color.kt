package com.gurnoor.orbit.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/** Raw palette. Screens never use these directly — they go through [OrbitColors]. */
internal object Palette {
    val Paper50 = Color(0xFFFAF7F1)
    val Paper100 = Color(0xFFF2EDE4)
    val Paper200 = Color(0xFFE6DFD3)
    val White = Color(0xFFFFFFFF)
    val Umber900 = Color(0xFF1C1A17)
    val Umber600 = Color(0xFF6B655C)
    val Umber500 = Color(0xFF766F65)
    val Umber400 = Color(0xFF9C958A)
    val Powder950 = Color(0xFF16302F)
    val Powder700 = Color(0xFF3E7A77)
    val Powder500 = Color(0xFF6FA9A5)
    val Powder300 = Color(0xFFA8C9C8)
    val Powder150 = Color(0xFFE3EEED)
    val Racing700 = Color(0xFFC2410C)
    val Racing500 = Color(0xFFF45B0B)
    val Racing100 = Color(0xFFFDE6D8)
}

/**
 * cal- tokens: the modern Google event palette so Orbit agrees with the Google Calendar app.
 * The first seven are offered; the rest only show other apps' events (the user's data).
 */
@Immutable
data class CalendarColors(
    val lavender: Color = Color(0xFF7986CB),
    val sage: Color = Color(0xFF33B679),
    val grape: Color = Color(0xFF8E24AA),
    val banana: Color = Color(0xFFF6BF26),
    val peacock: Color = Color(0xFF039BE5),
    val graphite: Color = Color(0xFF616161),
    val blueberry: Color = Color(0xFF3F51B5),
    // Never offered; display only.
    val flamingo: Color = Color(0xFFE67C73),
    val tangerine: Color = Color(0xFFF4511E),
    val basil: Color = Color(0xFF0B8043),
    val tomato: Color = Color(0xFFD50000),
) {
    /** By Google colour key ("1".."11"); null for unknown keys. */
    fun forKey(key: String?): Color? = when (key) {
        "1" -> lavender; "2" -> sage; "3" -> grape; "4" -> flamingo; "5" -> banana; "6" -> tangerine
        "7" -> peacock; "8" -> graphite; "9" -> blueberry; "10" -> basil; "11" -> tomato
        else -> null
    }
}

/** Semantic colour tokens from Figma "00 · Foundations — Warm paper" (spec §4.1). */
@Immutable
data class OrbitColors(
    val bgBase: Color = Palette.Paper50,
    val bgCard: Color = Palette.White,
    val bgCardRaised: Color = Palette.Paper100,
    val lineHairline: Color = Palette.Paper200,
    val textPrimary: Color = Palette.Umber900,
    val textSecondary: Color = Palette.Umber600,
    val textMuted: Color = Palette.Umber500,
    val textDone: Color = Palette.Umber400,
    val textOnPowder: Color = Palette.Powder950,
    val textOnRacing: Color = Palette.Umber900,
    val textRacing: Color = Palette.Racing700,
    val textPowder: Color = Palette.Powder700,
    val accentPowder: Color = Palette.Powder300,
    val accentPowderWash: Color = Palette.Powder150,
    val accentRacing: Color = Palette.Racing500,
    val accentRacingWash: Color = Palette.Racing100,
    val accentMist: Color = Palette.Powder500,
    // Daily log moods (DAILY_LOG_SPEC §3). Low moods are quiet umber, never red.
    val moodHappy: Color = Palette.Powder700,
    val moodCalm: Color = Palette.Powder300,
    val moodOkay: Color = Palette.Paper200,
    val moodSad: Color = Palette.Umber400,
    val moodDrained: Color = Palette.Umber600,
    /** Google event colours (CALENDAR_SPEC §3). Only for 3dp bars and 8–14dp dots, never fills. */
    val calendar: CalendarColors = CalendarColors(),
) {
    /** The ring track on the powder hero: mist at ~35%. */
    val ringTrack: Color get() = accentMist.copy(alpha = 0.35f)
    /** Ripple / pressed overlay: a soft umber, never Material purple. */
    val ripple: Color get() = textPrimary
    /** Scrim behind sheets. */
    val scrim: Color get() = textPrimary.copy(alpha = 0.28f)
    /** Behind the quick capture sheet (QUICK_CAPTURE_SPEC §3): text/primary at 0.30. */
    val captureScrim: Color get() = textPrimary.copy(alpha = 0.30f)
}
