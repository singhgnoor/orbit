package com.gurnoor.orbit.ui.phone

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.drawable.AdaptiveIconDrawable
import android.os.Build
import android.util.LruCache
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gurnoor.orbit.R
import com.gurnoor.orbit.domain.PatternFinder
import com.gurnoor.orbit.ui.OrbitScreen
import com.gurnoor.orbit.ui.components.CalmLink
import com.gurnoor.orbit.ui.components.Kicker
import com.gurnoor.orbit.ui.components.OrbitButton
import com.gurnoor.orbit.ui.components.OrbitChip
import com.gurnoor.orbit.ui.components.OrbitIcons
import com.gurnoor.orbit.ui.components.OrbitSheet
import com.gurnoor.orbit.ui.theme.OrbitTheme
import com.gurnoor.orbit.wellbeing.AppKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.format.TextStyle
import java.util.Locale

/** "3 h 10 m", "45 m", "0 m". */
fun dur(ms: Long): String {
    val m = (ms / 60_000L).toInt()
    return if (m >= 60) "${m / 60} h ${"%02d".format(m % 60)} m" else "$m m"
}

/**
 * P1 · Phone (ORBIT_3_SPEC §8.6): today's screen time, plan and phone side by side, apps, small
 * facts and one pattern. Information only: no goals, limits or scores, nothing to fill in.
 */
@Composable
fun PhoneScreen(vm: PhoneViewModel, onOpenAccess: () -> Unit) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val detail by vm.detail.collectAsStateWithLifecycle()
    val c = OrbitTheme.colors
    val sp = OrbitTheme.spacing
    OrbitScreen {
        item(key = "head") {
            Column {
                Kicker(stringResource(R.string.phone_kicker))
                Spacer(Modifier.height(sp.xs))
                val day = ui.date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())
                Text(
                    when (ui.mode) {
                        PhoneMode.DAY -> if (ui.isToday) stringResource(R.string.phone_title_today, day) else com.gurnoor.orbit.ui.Format.longDate(ui.date)
                        PhoneMode.WEEK -> stringResource(R.string.phone_title_week)
                        PhoneMode.MONTH -> stringResource(R.string.phone_title_month)
                    },
                    style = OrbitTheme.type.titleLg, color = c.textPrimary,
                )
            }
        }
        if (!ui.loaded) return@OrbitScreen
        if (!ui.access) {
            item(key = "access") {
                Column(Modifier.fillMaxWidth().clip(OrbitTheme.shapes.xl).background(c.bgCard).padding(sp.md)) {
                    Text(stringResource(R.string.phone_no_access), style = OrbitTheme.type.bodyMd, color = c.textPrimary)
                    CalmLink(stringResource(R.string.phone_no_access_link), onOpenAccess)
                }
            }
            return@OrbitScreen
        }
        item(key = "modes") {
            Row(horizontalArrangement = Arrangement.spacedBy(sp.xs), verticalAlignment = Alignment.CenterVertically) {
                OrbitChip(stringResource(R.string.phone_day), ui.mode == PhoneMode.DAY, { vm.setMode(PhoneMode.DAY) })
                OrbitChip(stringResource(R.string.phone_week), ui.mode == PhoneMode.WEEK, { vm.setMode(PhoneMode.WEEK) })
                OrbitChip(stringResource(R.string.phone_month), ui.mode == PhoneMode.MONTH, { vm.setMode(PhoneMode.MONTH) })
                Spacer(Modifier.weight(1f))
                Icon(OrbitIcons.ArrowLeft, stringResource(R.string.phone_earlier), tint = c.textSecondary,
                    modifier = Modifier.size(OrbitTheme.sizes.touchTarget).clip(OrbitTheme.shapes.pill).clickable { vm.shiftDate(if (ui.mode == PhoneMode.DAY) -1 else if (ui.mode == PhoneMode.WEEK) -7 else -30) }.padding(sp.sm))
                if (!ui.isToday) Icon(OrbitIcons.ArrowRight, stringResource(R.string.phone_later), tint = c.textSecondary,
                    modifier = Modifier.size(OrbitTheme.sizes.touchTarget).clip(OrbitTheme.shapes.pill).clickable { vm.shiftDate(if (ui.mode == PhoneMode.DAY) 1 else if (ui.mode == PhoneMode.WEEK) 7 else 30) }.padding(sp.sm))
            }
        }
        item(key = "hero") { Hero(ui) }
        if (ui.mode == PhoneMode.DAY && ui.screenMs != null) {
            item(key = "strip-k") { Kicker(stringResource(R.string.phone_side_by_side)) }
            item(key = "strip") { Strip(ui) }
        }
        if (ui.mode != PhoneMode.DAY) item(key = "bars") { Bars(ui) }
        if (ui.apps.isNotEmpty()) {
            item(key = "apps-k") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Kicker(stringResource(R.string.phone_apps), Modifier.weight(1f))
                    Text(stringResource(R.string.phone_labels), style = OrbitTheme.type.label, color = c.textPowder,
                        modifier = Modifier.clip(OrbitTheme.shapes.sm).clickable { vm.reviewLabels() }.padding(sp.xs))
                }
            }
            item(key = "apps") {
                Column(Modifier.fillMaxWidth().clip(OrbitTheme.shapes.xl).background(c.bgCard)) {
                    ui.apps.forEachIndexed { i, a ->
                        if (i > 0) HorizontalDivider(Modifier.padding(horizontal = sp.md), OrbitTheme.sizes.hairline, c.lineHairline)
                        AppLine(a.pkg, a.label, sub(a), dur(a.ms), kindLabel(a.kind)) { vm.open(a) }
                    }
                    if (ui.otherCount > 0) {
                        HorizontalDivider(Modifier.padding(horizontal = sp.md), OrbitTheme.sizes.hairline, c.lineHairline)
                        AppLine(null, stringResource(R.string.phone_everything_else), stringResource(R.string.phone_n_apps, ui.otherCount), dur(ui.otherMs), "", null)
                    }
                }
            }
        }
        ui.facts?.let { f ->
            item(key = "facts-k") { Kicker(stringResource(R.string.phone_small_facts)) }
            item(key = "facts") {
                Column(verticalArrangement = Arrangement.spacedBy(sp.sm)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(sp.sm)) {
                        Fact(f.unlocks.toString(), stringResource(R.string.phone_unlocks), Modifier.weight(1f))
                        Fact(dur(f.longestMin * 60_000L), stringResource(R.string.phone_longest), Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(sp.sm)) {
                        Fact(f.firstLook ?: "–", stringResource(R.string.phone_first_look), Modifier.weight(1f))
                        Fact(f.lastUse ?: "–", stringResource(R.string.phone_last_use), Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(sp.sm)) {
                        Fact(dur(f.afterBedMin * 60_000L), stringResource(R.string.phone_after_bed), Modifier.weight(1f))
                        Fact(f.checkIns.toString(), if (f.chatting > 0) stringResource(R.string.phone_checkins_chatting, f.chatting) else stringResource(R.string.phone_checkins), Modifier.weight(1f))
                    }
                }
            }
        }
        if (ui.mode == PhoneMode.DAY && ui.pattern != null) {
            item(key = "pattern-k") { Kicker(stringResource(R.string.phone_a_pattern)) }
            item(key = "pattern") { PatternCard(ui.pattern!!) }
        }
    }
    ui.review?.let { list -> LabelReview(list, onDone = vm::confirmLabels, onLater = vm::laterLabels) }
    detail?.let { d -> AppDetailSheet(d, vm) }
}

@Composable
private fun sub(a: AppRow): String {
    val opens = stringResource(R.string.phone_opens, a.opens)
    return if (a.chattingMs >= 60_000L) stringResource(R.string.phone_opens_chatting, opens, dur(a.chattingMs)) else opens
}

@Composable
fun kindLabel(k: AppKind): String = stringResource(
    when (k) { AppKind.HELPS -> R.string.phone_kind_helps; AppKind.NEUTRAL -> R.string.phone_kind_neutral; AppKind.DRIFT -> R.string.phone_kind_drift },
)

@Composable
private fun Hero(ui: PhoneUi) {
    val c = OrbitTheme.colors
    val sp = OrbitTheme.spacing
    Column(Modifier.fillMaxWidth().clip(OrbitTheme.shapes.xl).background(c.accentPowder).padding(sp.md)) {
        val ms = ui.screenMs
        if (ms == null) {
            // Honest gaps: no data is never shown as zero.
            Text(stringResource(R.string.phone_no_data), style = OrbitTheme.type.titleSm, color = c.textOnPowder)
            Text(stringResource(R.string.phone_no_data_caption), style = OrbitTheme.type.caption, color = c.textOnPowder)
            return@Column
        }
        Text(dur(ms), style = OrbitTheme.type.titleLg, color = c.textOnPowder)
        val line = when {
            ui.mode != PhoneMode.DAY -> stringResource(R.string.phone_avg_caption, ui.coveredDays)
            ui.usualDelta != null && ui.usualDelta <= -10 -> stringResource(R.string.phone_less_than_usual, dur(-ui.usualDelta * 60_000L), ui.date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault()))
            ui.usualDelta != null && ui.usualDelta >= 10 -> stringResource(R.string.phone_more_than_usual, dur(ui.usualDelta * 60_000L), ui.date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault()))
            ui.usualDelta != null -> stringResource(R.string.phone_about_usual, ui.date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault()))
            ui.coveredFraction in 0.01f..0.8f && !ui.isToday -> stringResource(R.string.phone_partial)
            else -> null
        }
        line?.let { Text(it, style = OrbitTheme.type.bodyMd, color = c.textOnPowder) }
        Spacer(Modifier.height(sp.md))
        val total = (ui.helpsMs + ui.neutralMs + ui.driftMs).coerceAtLeast(1)
        Row(Modifier.fillMaxWidth().height(OrbitTheme.sizes.phoneHeroBar), horizontalArrangement = Arrangement.spacedBy(sp.xxs)) {
            listOf(ui.helpsMs to c.textPrimary, ui.neutralMs to c.bgCard.copy(alpha = 0.7f), ui.driftMs to c.textPrimary.copy(alpha = 0.45f))
                .filter { it.first > 0 }
                .forEach { (v, col) -> Box(Modifier.weight(v.toFloat() / total).fillMaxWidth().height(OrbitTheme.sizes.phoneHeroBar).clip(OrbitTheme.shapes.pill).background(col)) }
        }
        Spacer(Modifier.height(sp.sm))
        Row(horizontalArrangement = Arrangement.spacedBy(sp.md)) {
            Legend(c.textPrimary, stringResource(R.string.phone_legend_helps, dur(ui.helpsMs)))
            Legend(c.bgCard.copy(alpha = 0.7f), stringResource(R.string.phone_legend_neutral, dur(ui.neutralMs)))
            Legend(c.textPrimary.copy(alpha = 0.45f), stringResource(R.string.phone_legend_drift, dur(ui.driftMs)))
        }
    }
}

@Composable
private fun Legend(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(OrbitTheme.sizes.legendDot).clip(OrbitTheme.shapes.pill).background(color))
        Spacer(Modifier.width(OrbitTheme.spacing.xs))
        Text(text, style = OrbitTheme.type.label, color = OrbitTheme.colors.textOnPowder)
    }
}

/** Plan above, phone below, on one 04:00 → 04:00 line. */
@Composable
private fun Strip(ui: PhoneUi) {
    val c = OrbitTheme.colors
    val sp = OrbitTheme.spacing
    val blockColor = c.accentPowder
    val helps = c.textPowder
    val neutral = c.textPrimary.copy(alpha = 0.3f)
    val drift = c.textPrimary.copy(alpha = 0.7f)
    val track = c.bgCardRaised
    val stroke = with(LocalDensity.current) { OrbitTheme.sizes.dashedStroke.toPx() }
    val desc = stringResource(R.string.phone_strip_cd)
    Column(Modifier.fillMaxWidth().clip(OrbitTheme.shapes.xl).background(c.bgCard).padding(sp.md).semantics { contentDescription = desc }) {
        Text(stringResource(R.string.phone_what_you_placed), style = OrbitTheme.type.caption, color = c.textSecondary)
        Spacer(Modifier.height(sp.xs))
        ComposeCanvas(Modifier.fillMaxWidth().height(OrbitTheme.sizes.phoneStripBlock)) {
            ui.blocks.forEach { (a, b) ->
                val x = size.width * a.coerceIn(0f, 1f)
                val w = (size.width * b.coerceIn(0f, 1f) - x).coerceAtLeast(stroke * 2)
                drawRoundRect(blockColor, Offset(x + stroke / 2, stroke / 2), Size(w - stroke, size.height - stroke), CornerRadius(size.height / 4), style = Stroke(stroke))
            }
        }
        Spacer(Modifier.height(sp.sm))
        Text(stringResource(R.string.phone_what_phone_saw), style = OrbitTheme.type.caption, color = c.textSecondary)
        Spacer(Modifier.height(sp.xs))
        ComposeCanvas(Modifier.fillMaxWidth().height(OrbitTheme.sizes.phoneStrip)) {
            drawRoundRect(track, cornerRadius = CornerRadius(size.height / 4))
            ui.strip.forEach { p ->
                val x = size.width * p.from.coerceIn(0f, 1f)
                val w = (size.width * p.to.coerceIn(0f, 1f) - x).coerceAtLeast(1.5f)
                drawRect(when (p.kind) { AppKind.HELPS -> helps; AppKind.NEUTRAL -> neutral; AppKind.DRIFT -> drift }, Offset(x, 0f), Size(w, size.height))
            }
        }
        Spacer(Modifier.height(sp.xs))
        Row(Modifier.fillMaxWidth()) {
            listOf("04", "10", "16", "22", "04").forEachIndexed { i, t ->
                Text(t, style = OrbitTheme.type.monoNum, color = c.textSecondary)
                if (i < 4) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** Week / month: one bar per day; days without data are soft outlines. */
@Composable
private fun Bars(ui: PhoneUi) {
    val c = OrbitTheme.colors
    val sp = OrbitTheme.spacing
    val max = ui.bars.maxOfOrNull { it.totalMs }?.coerceAtLeast(1) ?: 1
    val helps = c.textPowder
    val neutral = c.textPrimary.copy(alpha = 0.3f)
    val drift = c.textPrimary.copy(alpha = 0.7f)
    val outline = c.lineHairline
    val stroke = with(LocalDensity.current) { OrbitTheme.sizes.hairline.toPx() * 2 }
    Column(Modifier.fillMaxWidth().clip(OrbitTheme.shapes.xl).background(c.bgCard).padding(sp.md)) {
        ComposeCanvas(Modifier.fillMaxWidth().height(OrbitTheme.sizes.weekChartHeight)) {
            val n = ui.bars.size
            val slot = size.width / n
            val w = slot * 0.62f
            ui.bars.forEachIndexed { i, b ->
                val x = i * slot + (slot - w) / 2
                if (!b.covered) {
                    drawRoundRect(outline, Offset(x, size.height * 0.55f), Size(w, size.height * 0.45f), CornerRadius(w / 4), style = Stroke(stroke))
                } else {
                    var y = size.height
                    listOf(b.helpsMs to helps, b.neutralMs to neutral, b.driftMs to drift).forEach { (v, col) ->
                        val h = size.height * v / max
                        y -= h
                        drawRect(col, Offset(x, y), Size(w, h))
                    }
                }
            }
        }
        if (ui.mode == PhoneMode.WEEK) {
            Spacer(Modifier.height(sp.xs))
            Row(Modifier.fillMaxWidth()) {
                ui.bars.forEach { b ->
                    Text(b.date.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()), style = OrbitTheme.type.monoNum, color = c.textSecondary,
                        modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
    }
}

@Composable
private fun AppLine(pkg: String?, label: String, sub: String, time: String, kind: String, onClick: (() -> Unit)?) {
    val c = OrbitTheme.colors
    val sp = OrbitTheme.spacing
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(horizontal = sp.md, vertical = sp.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(pkg)
        Spacer(Modifier.width(sp.sm))
        Column(Modifier.weight(1f)) {
            Text(label, style = OrbitTheme.type.bodyStrong, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, style = OrbitTheme.type.caption, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(time, style = OrbitTheme.type.monoMd, color = c.textPrimary)
            if (kind.isNotEmpty()) Text(kind, style = OrbitTheme.type.caption, color = c.textSecondary)
        }
    }
}

private val iconCache = LruCache<String, ImageBitmap>(64)

/**
 * The app's own icon, read from this phone at runtime (never bundled): its monochrome layer
 * (Android 13+) tinted text/secondary, or the full icon turned into one umber tone. Uninstalled
 * apps get the stand-in grid.
 */
@Composable
fun AppIcon(pkg: String?) {
    val c = OrbitTheme.colors
    val context = LocalContext.current
    val tint = c.textSecondary.toArgb()
    val px = with(LocalDensity.current) { OrbitTheme.sizes.phoneAppGlyph.roundToPx() }
    // Keyed by package: a reused row never keeps another app's icon.
    var icon by remember(pkg) { mutableStateOf(pkg?.let { iconCache.get(it) }) }
    LaunchedEffect(pkg) {
        if (pkg != null && icon == null) icon = withContext(Dispatchers.Default) { loadIcon(context, pkg, tint, px) }?.also { iconCache.put(pkg, it) }
    }
    Box(Modifier.size(OrbitTheme.sizes.phoneAppIcon).clip(OrbitTheme.shapes.md).background(c.bgCardRaised), contentAlignment = Alignment.Center) {
        val i = icon
        if (i != null) Image(i, null, Modifier.size(OrbitTheme.sizes.phoneAppGlyph))
        else Icon(OrbitIcons.Grid, null, tint = c.textSecondary, modifier = Modifier.size(OrbitTheme.sizes.iconMd))
    }
}

private fun loadIcon(context: Context, pkg: String, tint: Int, px: Int): ImageBitmap? = runCatching {
    val d = context.packageManager.getApplicationIcon(pkg)
    val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val mono = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) (d as? AdaptiveIconDrawable)?.monochrome else null
    if (mono != null) {
        // The monochrome layer has the adaptive 108dp canvas: draw it larger so the glyph fills the tile.
        val pad = px / 4
        mono.setBounds(-pad, -pad, px + pad, px + pad)
        mono.colorFilter = PorterDuffColorFilter(tint, PorterDuff.Mode.SRC_IN)
        mono.draw(canvas)
    } else {
        d.setBounds(0, 0, px, px)
        // One umber tone: luminance to alpha over the tint.
        val r = android.graphics.Color.red(tint) / 255f
        val g = android.graphics.Color.green(tint) / 255f
        val b = android.graphics.Color.blue(tint) / 255f
        val m = ColorMatrix(floatArrayOf(
            0f, 0f, 0f, 0f, r * 255,
            0f, 0f, 0f, 0f, g * 255,
            0f, 0f, 0f, 0f, b * 255,
            -0.21f, -0.72f, -0.07f, 0.9f, 0.55f * 255,
        ))
        d.colorFilter = ColorMatrixColorFilter(m)
        d.draw(canvas)
    }
    bmp.asImageBitmap()
}.getOrNull()

@Composable
private fun Fact(value: String, label: String, modifier: Modifier) {
    val c = OrbitTheme.colors
    Column(modifier.clip(OrbitTheme.shapes.xl).background(c.bgCard).padding(OrbitTheme.spacing.md)) {
        Text(value, style = OrbitTheme.type.titleMd, color = c.textPrimary)
        Text(label, style = OrbitTheme.type.caption, color = c.textSecondary)
    }
}

@Composable
private fun PatternCard(r: PatternFinder.Result) {
    val c = OrbitTheme.colors
    val sp = OrbitTheme.spacing
    Column(Modifier.fillMaxWidth().clip(OrbitTheme.shapes.xl).background(c.bgCard).padding(sp.md)) {
        when (r) {
            is PatternFinder.Result.Learning -> Text(stringResource(R.string.pattern_learning, r.usable, r.needed), style = OrbitTheme.type.bodyMd, color = c.textSecondary)
            PatternFinder.Result.NothingClear -> Text(stringResource(R.string.pattern_nothing), style = OrbitTheme.type.bodyMd, color = c.textSecondary)
            is PatternFinder.Result.Found -> {
                val p = r.pattern
                val sleep = p.kind == PatternFinder.Kind.LATE_DRIFT_SLEEP
                val headline = when (p.kind) {
                    PatternFinder.Kind.LATE_DRIFT_SLEEP -> stringResource(
                        if (p.withValue < p.withoutValue) R.string.pattern_sleep_less else R.string.pattern_sleep_more,
                        p.app ?: stringResource(R.string.pattern_phone), p.withN, dur(p.difference * 60_000L), p.withoutN,
                    )
                    PatternFinder.Kind.DRIFT_MOOD -> stringResource(R.string.pattern_mood, p.withN, p.withValue, p.withoutN, p.withoutValue)
                    PatternFinder.Kind.DEEP_UNLOCKS_DONE -> stringResource(R.string.pattern_deep, p.withN, p.withValue, p.withoutN, p.withoutValue)
                    PatternFinder.Kind.FIRST_LOOK_DONE -> stringResource(R.string.pattern_first_look, p.withN, p.withValue, p.withoutN, p.withoutValue)
                }
                Text(headline, style = OrbitTheme.type.titleSm, color = c.textPrimary)
                Spacer(Modifier.height(sp.sm))
                val max = maxOf(p.withValue, p.withoutValue).coerceAtLeast(1)
                PatternBar(stringResource(R.string.pattern_with, p.withN), p.withValue.toFloat() / max, if (sleep) dur(p.withValue * 60_000L) else "${p.withValue}%", c.textPrimary.copy(alpha = 0.7f))
                PatternBar(stringResource(R.string.pattern_without, p.withoutN), p.withoutValue.toFloat() / max, if (sleep) dur(p.withoutValue * 60_000L) else "${p.withoutValue}%", c.accentPowder)
                Spacer(Modifier.height(sp.xs))
                Text(stringResource(R.string.pattern_not_proof), style = OrbitTheme.type.caption, color = c.textSecondary)
            }
        }
    }
}

@Composable
private fun PatternBar(label: String, frac: Float, value: String, color: Color) {
    val c = OrbitTheme.colors
    Column(Modifier.padding(vertical = OrbitTheme.spacing.xxs)) {
        Text(label, style = OrbitTheme.type.caption, color = c.textSecondary)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                Box(Modifier.fillMaxWidth(frac.coerceIn(0.05f, 1f)).height(OrbitTheme.sizes.phoneHeroBar).clip(OrbitTheme.shapes.pill).background(color))
            }
            Spacer(Modifier.width(OrbitTheme.spacing.sm))
            Text(value, style = OrbitTheme.type.monoMd, color = c.textPrimary)
        }
    }
}

/** §8.4: the 8 most-used apps, Drift suggested for feeds; one confirm. */
@Composable
private fun LabelReview(list: List<LabelSuggestion>, onDone: (Map<Long, AppKind>) -> Unit, onLater: () -> Unit) {
    val c = OrbitTheme.colors
    val sp = OrbitTheme.spacing
    val picks = remember(list) { mutableStateMapOf<Long, AppKind>().apply { list.forEach { put(it.app.id, it.suggested) } } }
    OrbitSheet(onDismiss = onLater) {
        Text(stringResource(R.string.labels_title), style = OrbitTheme.type.titleMd, color = c.textPrimary)
        Text(stringResource(R.string.labels_caption), style = OrbitTheme.type.caption, color = c.textSecondary)
        Spacer(Modifier.height(sp.md))
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
        list.forEach { s ->
            Row(Modifier.fillMaxWidth().padding(vertical = sp.xs), verticalAlignment = Alignment.CenterVertically) {
                AppIcon(s.app.packageName)
                Spacer(Modifier.width(sp.sm))
                Column(Modifier.weight(1f)) {
                    Text(s.app.label, style = OrbitTheme.type.bodyStrong, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(stringResource(R.string.labels_week, dur(s.ms)), style = OrbitTheme.type.caption, color = c.textSecondary)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(sp.xs), modifier = Modifier.padding(bottom = sp.sm)) {
                AppKind.entries.forEach { k -> OrbitChip(kindLabel(k), picks[s.app.id] == k, { picks[s.app.id] = k }) }
            }
        }
        }
        Spacer(Modifier.height(sp.md))
        OrbitButton(stringResource(R.string.labels_confirm), { onDone(picks.toMap()) }, Modifier.fillMaxWidth())
        CalmLink(stringResource(R.string.labels_later), onLater, Modifier.fillMaxWidth())
    }
}

/** One app: the last 4 weeks, times of day, longest stretches; its label and its check-in. */
@Composable
private fun AppDetailSheet(d: AppDetail, vm: PhoneViewModel) {
    val c = OrbitTheme.colors
    val sp = OrbitTheme.spacing
    OrbitSheet(onDismiss = vm::closeDetail) {
      Column(Modifier.verticalScroll(rememberScrollState())) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIcon(d.app.pkg)
            Spacer(Modifier.width(sp.sm))
            Text(d.app.label, style = OrbitTheme.type.titleMd, color = c.textPrimary)
        }
        Spacer(Modifier.height(sp.md))
        Kicker(stringResource(R.string.app_four_weeks))
        Spacer(Modifier.height(sp.xs))
        val max = d.days.maxOfOrNull { it.second }?.coerceAtLeast(1) ?: 1
        val bar = c.textPrimary.copy(alpha = 0.6f)
        val empty = c.lineHairline
        ComposeCanvas(Modifier.fillMaxWidth().height(OrbitTheme.sizes.phoneHourChart)) {
            val slot = size.width / d.days.size
            d.days.forEachIndexed { i, (_, ms) ->
                val h = (size.height * ms / max).coerceAtLeast(2f)
                drawRect(if (ms == 0L) empty else bar, Offset(i * slot + slot * 0.15f, size.height - h), Size(slot * 0.7f, h))
            }
        }
        Spacer(Modifier.height(sp.md))
        Kicker(stringResource(R.string.app_times_of_day))
        Spacer(Modifier.height(sp.xs))
        val hmax = d.hours.maxOrNull()?.coerceAtLeast(1) ?: 1
        val hourColor = c.accentPowder
        ComposeCanvas(Modifier.fillMaxWidth().height(OrbitTheme.sizes.phoneHourChart)) {
            val slot = size.width / 24
            d.hours.forEachIndexed { i, ms ->
                val h = (size.height * ms / hmax).coerceAtLeast(2f)
                drawRect(if (ms == 0L) empty else hourColor, Offset(i * slot + slot * 0.15f, size.height - h), Size(slot * 0.7f, h))
            }
        }
        Row(Modifier.fillMaxWidth()) {
            listOf("00", "06", "12", "18", "24").forEachIndexed { i, t ->
                Text(t, style = OrbitTheme.type.monoNum, color = c.textSecondary)
                if (i < 4) Spacer(Modifier.weight(1f))
            }
        }
        if (d.longest.isNotEmpty()) {
            Spacer(Modifier.height(sp.md))
            Kicker(stringResource(R.string.app_longest))
            d.longest.forEach { (at, min) ->
                val t = at.atZone(java.time.ZoneId.systemDefault())
                Text(stringResource(R.string.app_longest_line, dur(min * 60_000L), com.gurnoor.orbit.ui.Format.longDate(t.toLocalDate()), com.gurnoor.orbit.ui.Format.time(t.toLocalTime())),
                    style = OrbitTheme.type.bodyMd, color = c.textPrimary)
            }
        }
        Spacer(Modifier.height(sp.md))
        Kicker(stringResource(R.string.app_label))
        Spacer(Modifier.height(sp.xs))
        Row(horizontalArrangement = Arrangement.spacedBy(sp.xs)) {
            AppKind.entries.forEach { k -> OrbitChip(kindLabel(k), d.app.kind == k, { vm.setKind(d.app, k) }) }
        }
        Spacer(Modifier.height(sp.md))
        Row(Modifier.fillMaxWidth().clip(OrbitTheme.shapes.lg).clickable { vm.setCheckIn(d.app, !d.app.checkIn) }.padding(vertical = sp.sm), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.app_checkin), style = OrbitTheme.type.bodyStrong, color = c.textPrimary)
                Text(stringResource(R.string.app_checkin_caption), style = OrbitTheme.type.caption, color = c.textSecondary)
            }
            com.gurnoor.orbit.ui.screens.settings.OrbitSwitch(d.app.checkIn, { vm.setCheckIn(d.app, it) }, stringResource(R.string.app_checkin))
        }
        Spacer(Modifier.height(sp.lg))
      }
    }
}
