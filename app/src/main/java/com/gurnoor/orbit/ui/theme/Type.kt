package com.gurnoor.orbit.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.gurnoor.orbit.R

val Fraunces = FontFamily(
    Font(R.font.fraunces_light, FontWeight.Light),
    Font(R.font.fraunces_regular, FontWeight.Normal),
)

val InstrumentSans = FontFamily(
    Font(R.font.instrument_sans_regular, FontWeight.Normal),
    Font(R.font.instrument_sans_medium, FontWeight.Medium),
    Font(R.font.instrument_sans_semibold, FontWeight.SemiBold),
)

val GeistMono = FontFamily(Font(R.font.geist_mono_medium, FontWeight.Medium))

// Centre text inside its line box, like Figma does.
private val Centered = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Center,
    trim = LineHeightStyle.Trim.None,
)

private fun style(family: FontFamily, weight: FontWeight, size: Float, lineHeight: Float, tracking: Float = 0f) =
    TextStyle(
        fontFamily = family,
        fontWeight = weight,
        fontSize = size.sp,
        lineHeight = (size * lineHeight).sp,
        letterSpacing = tracking.em,
        lineHeightStyle = Centered,
    )

/** Type scale from spec §4.2. Serif for personal moments, sans for UI, mono for numbers. */
@Immutable
data class OrbitTypography(
    val displayXl: TextStyle = style(Fraunces, FontWeight.Light, 72f, 1.10f, -0.01f),
    val wordmark: TextStyle = style(Fraunces, FontWeight.Light, 44f, 1.10f, -0.01f),
    /** The smaller wordmark at the top of the side menu. */
    val drawerWordmark: TextStyle = style(Fraunces, FontWeight.Light, 32f, 1.10f, -0.01f),
    val titleLg: TextStyle = style(Fraunces, FontWeight.Normal, 26f, 1.20f, -0.005f),
    val titleMd: TextStyle = style(Fraunces, FontWeight.Normal, 22f, 1.20f),
    val titleSm: TextStyle = style(Fraunces, FontWeight.Normal, 17f, 1.25f),
    val bodyLg: TextStyle = style(InstrumentSans, FontWeight.Normal, 16f, 1.39f),
    val bodyEmphasis: TextStyle = style(InstrumentSans, FontWeight.SemiBold, 15f, 1.35f),
    val bodyStrong: TextStyle = style(InstrumentSans, FontWeight.Medium, 14f, 1.35f),
    val bodyMd: TextStyle = style(InstrumentSans, FontWeight.Normal, 14f, 1.39f),
    val caption: TextStyle = style(InstrumentSans, FontWeight.Normal, 12f, 1.35f),
    val label: TextStyle = style(InstrumentSans, FontWeight.SemiBold, 12f, 1.29f),
    val labelCaps: TextStyle = style(InstrumentSans, FontWeight.SemiBold, 11f, 1.29f, 0.08f),
    val monoNum: TextStyle = style(GeistMono, FontWeight.Medium, 13f, 1.29f),
    /** Button label: Label weight at body size so the 56dp CTA reads clearly. */
    val button: TextStyle = style(InstrumentSans, FontWeight.SemiBold, 15f, 1.29f),
    /** Ring count ("1/3") on the hero. */
    val ringCount: TextStyle = style(Fraunces, FontWeight.Normal, 26f, 1.20f),
    /** Slot numbers in the plan tiles and the wind-down list. */
    val slotNumber: TextStyle = style(Fraunces, FontWeight.Normal, 22f, 1.20f),
    // Calendar addendum.
    /** Timeline hour labels and event start times. */
    val mono11: TextStyle = style(GeistMono, FontWeight.Medium, 11f, 1.29f),
    /** "+ Add" pills, chips on the timeline, Big 3 "Suggested 17:00". */
    val label11: TextStyle = style(InstrumentSans, FontWeight.SemiBold, 11f, 1.29f),
    /** Course codes inside C6's mini week grid. */
    val label9: TextStyle = style(InstrumentSans, FontWeight.SemiBold, 9f, 1.2f),
    /** The mono date/time line on the event preview card. */
    val monoMd: TextStyle = style(GeistMono, FontWeight.Medium, 15f, 1.3f),
)

/** Loads the six font files into Compose's shared cache off the main thread. */
object FontWarmUp {
    suspend fun run(context: android.content.Context) {
        val resolver = androidx.compose.ui.text.font.createFontFamilyResolver(context)
        for (f in listOf(InstrumentSans, Fraunces, GeistMono)) runCatching { resolver.preload(f) }
    }
}
