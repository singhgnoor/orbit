package com.gurnoor.orbit.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Spacing scale (spec §4.3). */
@Immutable
data class OrbitSpacing(
    val xxs: Dp = 4.dp,
    val xs: Dp = 8.dp,
    val sm: Dp = 12.dp,
    val md: Dp = 16.dp,
    val lg: Dp = 20.dp,
    val xl: Dp = 24.dp,
    val xxl: Dp = 32.dp,
    val xxxl: Dp = 40.dp,
    /** Side padding of every screen. */
    val screen: Dp = 24.dp,
    /** Gap between sections. */
    val section: Dp = 18.dp,
    /** Gap between stacked cards (task rows, notes). */
    val stack: Dp = 10.dp,
)

@Immutable
data class OrbitShapes(
    val sm: Shape = RoundedCornerShape(8.dp),
    val md: Shape = RoundedCornerShape(12.dp),
    val lg: Shape = RoundedCornerShape(16.dp),
    val xl: Shape = RoundedCornerShape(20.dp),
    val pill: Shape = CircleShape,
    /** The rounded checkbox on task rows. */
    val check: Shape = RoundedCornerShape(6.dp),
    /** Side menu: rounded only on the edge that faces the content. */
    val drawer: Shape = RoundedCornerShape(topEnd = 20.dp, bottomEnd = 20.dp),
    /** CalendarSheet: white, top radius 28. */
    val sheet: Shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    /** GentleNote card. */
    val note: Shape = RoundedCornerShape(14.dp),
    val xs: Shape = RoundedCornerShape(4.dp),
)

/** Fixed component sizes. Kept here so screens contain no raw dp values. */
@Immutable
data class OrbitSizes(
    val touchTarget: Dp = 48.dp,
    val hairline: Dp = 1.dp,
    val selectedBorder: Dp = 1.dp,
    val todayRing: Dp = 2.dp,
    val navBarHeight: Dp = 84.dp,
    val navPillWidth: Dp = 60.dp,
    val navPillHeight: Dp = 32.dp,
    val iconSm: Dp = 16.dp,
    val icon: Dp = 20.dp,
    val iconMd: Dp = 22.dp,
    val iconLg: Dp = 24.dp,
    val iconStroke: Float = 1.75f,
    val taskRowHeight: Dp = 64.dp,
    val checkbox: Dp = 22.dp,
    val checkboxStroke: Dp = 1.5.dp,
    val button: Dp = 56.dp,
    val chip: Dp = 32.dp,
    val chipLarge: Dp = 44.dp,
    val levelBadge: Dp = 48.dp,
    val iconTile: Dp = 44.dp,
    val heroRing: Dp = 108.dp,
    val heroRingStroke: Dp = 12.dp,
    val planetDot: Dp = 14.dp,
    val progressBar: Dp = 8.dp,
    val stepBar: Dp = 4.dp,
    val weekDot: Dp = 12.dp,
    val weekDotGap: Dp = 6.dp,
    val weekCircle: Dp = 30.dp,
    val calendarBar: Dp = 3.dp,
    val fab: Dp = 56.dp,
    val micButton: Dp = 44.dp,
    val slotTileHeight: Dp = 88.dp,
    val revealHero: Dp = 200.dp,
    val revealOrbit: Dp = 140.dp,
    val revealCore: Dp = 64.dp,
    val revealMoon: Dp = 16.dp,
    val dashedStroke: Dp = 1.5.dp,
    val widgetRing: Dp = 64.dp,
    val introMark: Dp = 288.dp,
    val introRise: Dp = 56.dp,
    val introTextRise: Dp = 8.dp,
    val sheetHandleWidth: Dp = 36.dp,
    val sheetHandleHeight: Dp = 4.dp,
    val toggleWidth: Dp = 44.dp,
    val toggleHeight: Dp = 26.dp,
    val toggleKnob: Dp = 22.dp,
    val toggleInset: Dp = 2.dp,
    val drawerWidth: Dp = 304.dp,
    val drawerMark: Dp = 56.dp,
    /** Laid out at 40dp; Compose still extends its touch area to the 48dp minimum. */
    val menuButton: Dp = 40.dp,
    // Daily log (DAILY_LOG_SPEC §3).
    val anchorIconChip: Dp = 40.dp,
    /** An anchor row's tag pill wraps past this, so the anchor name keeps its room. */
    val anchorTagMax: Dp = 120.dp,
    val anchorMark: Dp = 24.dp,
    val dayRing: Dp = 112.dp,
    val moodOrb: Dp = 36.dp,
    val moodOrbSelected: Dp = 40.dp,
    val moodHalo: Dp = 52.dp,
    val moodHaloStroke: Dp = 2.dp,
    val skyDot: Dp = 16.dp,
    val skyToday: Dp = 18.dp,
    val skyRingStroke: Dp = 1.5.dp,
    val monthCell: Dp = 28.dp,
    val monthStar: Dp = 18.dp,
    val monthFuture: Dp = 4.dp,
    val sealedStar: Dp = 52.dp,
    val sealedStarCore: Dp = 40.dp,
    val stepperDot: Dp = 28.dp,
    val legendDot: Dp = 8.dp,
    val sleepDial: Dp = 248.dp,
    val dialHandle: Dp = 34.dp,
    val dialHitRadius: Dp = 28.dp,
    val scoreRing: Dp = 84.dp,
    val scoreRingStroke: Dp = 8.dp,
    val factorBar: Dp = 6.dp,
    val weekChartHeight: Dp = 156.dp,
    val weekBar: Dp = 14.dp,
    val miniTile: Dp = 92.dp,
    val xpFloat: Dp = 18.dp,
    // Calendar addendum (CALENDAR_SPEC §3).
    val timelineAxis: Dp = 44.dp,
    val timelineItemX: Dp = 48.dp,
    val timelineHourPlan: Dp = 32.dp,
    val timelineHourToday: Dp = 26.dp,
    val timelineMinItem: Dp = 22.dp,
    val timelineTwoLine: Dp = 40.dp,
    val timelineInset: Dp = 1.dp,
    val timelineGap: Dp = 2.dp,
    val nowLine: Dp = 1.5.dp,
    val nowDot: Dp = 8.dp,
    val colourDot: Dp = 8.dp,
    // Orbit 3 · task size marks (ORBIT_3_SPEC §4.1).
    val sizeMarkQuick: Dp = 8.dp,
    val sizeMarkMedium: Dp = 14.dp,
    val sizeMarkDeep: Dp = 20.dp,
    val sizeMarkRing: Dp = 1.5.dp,
    // Shape your day (ORBIT_3_SPEC §5.1): 88dp per hour, so 15 minutes is 22dp.
    val shapeHour: Dp = 88.dp,
    val shapeHandleWidth: Dp = 44.dp,
    val shapeHandleHeight: Dp = 16.dp,
    val shapeHandleBar: Dp = 14.dp,
    val shapeHandleHit: Dp = 32.dp,
    val shapeTrayChip: Dp = 168.dp,
    val shapeTrayChipHeight: Dp = 64.dp,
    val shapeLift: Dp = 10.dp,
    val shapeEdge: Dp = 72.dp,
    val shapeHeroBar: Dp = 8.dp,
    val shapeGrab: Dp = 20.dp,
    val shapeCorner: Dp = 12.dp,
    /** The lifted block's tilt in degrees (S2). */
    val shapeTilt: Float = -1.5f,
    val colourDotLg: Dp = 10.dp,
    val previewBar: Dp = 4.dp,
    val swatch: Dp = 24.dp,
    val swatchFrame: Dp = 36.dp,
    val swatchRing: Dp = 2.dp,
    val swatchRingGap: Dp = 3.dp,
    val dashOn: Dp = 4.dp,
    val dashOff: Dp = 3.dp,
    val switchKnob: Dp = 20.dp,
    val legendSwatch: Dp = 14.dp,
    val editButtonWidth: Dp = 120.dp,
    val weekGridHeight: Dp = 180.dp,
    val weekMiniBar: Dp = 2.dp,
    /** CM2: items rise this far as they fade in. */
    val timelineRise: Dp = 6.dp,
    /** Below this height a timeline item is a single centred line. */
    val timelineCompact: Dp = 30.dp,
    /** Corner radius matching shapes.sm, for dashed outlines drawn by hand. */
    val radiusSm: Dp = 8.dp,
    val legendDash: Dp = 3.dp,
    val legendGap: Dp = 2.dp,
    val nudge: Dp = 2.dp,
    // Quick capture (QUICK_CAPTURE_SPEC §3).
    val captureHalo: Dp = 144.dp,
    val captureRing: Dp = 112.dp,
    val captureRingStroke: Dp = 1.5.dp,
    val captureDisc: Dp = 80.dp,
    val captureMicIcon: Dp = 32.dp,
    val captureCheck: Dp = 44.dp,
    // Orbit 3 · Phone (P1)
    val phoneStrip: Dp = 18.dp,
    val phoneStripBlock: Dp = 14.dp,
    val phoneHeroBar: Dp = 10.dp,
    val phoneAppIcon: Dp = 40.dp,
    val phoneAppGlyph: Dp = 24.dp,
    val phoneHourChart: Dp = 56.dp,
)
