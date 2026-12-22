package com.gurnoor.orbit.ui.shape

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gurnoor.orbit.R
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.data.CalendarState
import com.gurnoor.orbit.data.DayView
import com.gurnoor.orbit.data.EventDraft
import com.gurnoor.orbit.data.EverydayBlockEntity
import com.gurnoor.orbit.data.EverydayOverrideEntity
import com.gurnoor.orbit.data.TaskEntity
import com.gurnoor.orbit.data.effectiveSize
import com.gurnoor.orbit.data.minutes
import com.gurnoor.orbit.domain.ColorKind
import com.gurnoor.orbit.domain.CalColour
import com.gurnoor.orbit.domain.ColourPicker
import com.gurnoor.orbit.domain.DayShifter
import com.gurnoor.orbit.domain.EventSource
import com.gurnoor.orbit.domain.EverydayBlock
import com.gurnoor.orbit.domain.EverydayOverride
import com.gurnoor.orbit.domain.EverydayPlacer
import com.gurnoor.orbit.domain.Fixed
import com.gurnoor.orbit.domain.OrbitEventKind
import com.gurnoor.orbit.domain.ReminderRule
import com.gurnoor.orbit.domain.ShapeMath
import com.gurnoor.orbit.domain.Span
import com.gurnoor.orbit.domain.TaskSize
import com.gurnoor.orbit.domain.TaskStatus
import com.gurnoor.orbit.ui.UndoLine
import com.gurnoor.orbit.widget.OrbitWidgetUpdater
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** A class or event from another calendar (or an Orbit event that isn't a task): it never moves. */
data class FixedItem(val key: String, val title: String, val span: Span, val colorKey: String?, val displayColor: Int)

data class EverydayItem(val blockId: Long, val name: String, val span: Span, val window: Span, val clash: Boolean, val fromEvent: Boolean)

/** An Orbit block: one task, or the day's Quick ones ([quick] non-empty). */
data class BlockItem(
    val key: String,
    val title: String,
    val span: Span,
    val task: TaskEntity? = null,
    val quick: List<TaskEntity> = emptyList(),
    /** Big 3 slot (1–3), shown as "1 · Read chapter 4". */
    val slot: Int? = null,
    /** Kept only in Orbit (no calendar to write to). */
    val local: Boolean = false,
    val colour: CalColour = CalColour.SAGE,
) {
    val isQuick: Boolean get() = key.startsWith("quick:")
    val done: Boolean get() = if (isQuick) quick.isNotEmpty() && quick.all { it.status == TaskStatus.DONE } else task?.status == TaskStatus.DONE
}

/** Something waiting for a place. */
data class TrayItem(
    val key: String,
    val title: String,
    val minutes: Int,
    val size: TaskSize,
    val bigThree: Boolean,
    val task: TaskEntity? = null,
    val quickCount: Int = 0,
) {
    val isQuick: Boolean get() = key.startsWith("quick:")
}

data class ShiftPreview(val result: DayShifter.Result, val titles: Map<Long, String>)

data class ShapeUi(
    val loaded: Boolean = false,
    val date: LocalDate = LocalDate.now(),
    val isToday: Boolean = false,
    val nowMin: Int = 0,
    val fixed: List<FixedItem> = emptyList(),
    val everyday: List<EverydayItem> = emptyList(),
    val blocks: List<BlockItem> = emptyList(),
    val tray: List<TrayItem> = emptyList(),
    val canWrite: Boolean = false,
    val placedMinutes: Int = 0,
    val freeMinutes: Int = 0,
    val hasEveryday: Boolean = false,
    val breathingRoom: Boolean = true,
) {
    val openMinutes: Int get() = (freeMinutes - placedMinutes).coerceAtLeast(0)
    val overfull: Boolean get() = placedMinutes > freeMinutes
    /** Where the block at [key] would clash (a fixed item or everyday block under it). */
    fun clashFor(span: Span, key: String?): Boolean =
        fixed.any { it.span.overlaps(span) } || blocks.any { it.key != key && it.span.overlaps(span) }
    fun busySpans(except: String? = null): List<Span> =
        fixed.map { it.span } + everyday.map { it.span } + blocks.filter { it.key != except }.map { it.span }
    val slipped: Boolean get() = isToday && DayShifter.slipped(blocks.filter { !it.isQuick || it.quick.any { q -> q.status != TaskStatus.DONE } }
        .map { DayShifter.Block(0, it.span, it.done) }, nowMin)
}

/**
 * Shape your day (ORBIT_3_SPEC §5). Drops write to the Orbit calendar on release only, one event
 * per task (`task:<id>`) and one for the Quick ones (`quick:<date>`), serialised and conflated so
 * ten quick drags leave one event at the last position. Without a calendar, blocks live in Orbit.
 */
class ShapeViewModel(private val c: AppContainer, val date: LocalDate) : ViewModel() {

    private val zone: ZoneId get() = c.clock.zone()
    private val isToday = date == c.clock.today()
    private fun dayStart() = date.atStartOfDay(zone)

    /** P4: minutes away from the phone and pickups in a finished block (null without usage data). */
    suspend fun blockQuiet(span: Span): Pair<Int, Int>? {
        if (!c.wellbeing.hasAccess()) return null
        val from = dayStart().plusMinutes(span.start.toLong()).toInstant().toEpochMilli()
        val to = dayStart().plusMinutes(span.end.toLong()).toInstant().toEpochMilli()
        if (to > System.currentTimeMillis()) return null
        return runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { c.wellbeing.blockQuiet(from, to) } }.getOrNull()
    }
    private fun toMin(i: Instant): Int = Duration.between(dayStart().toInstant(), i).toMinutes().toInt()
    private fun toInstant(m: Int): Instant = dayStart().plusMinutes(m.toLong()).toInstant()
    private fun nowMin(): Int = toMin(c.clock.instant())

    private val ticks = flow { while (true) { emit(Unit); delay(60_000L - System.currentTimeMillis() % 60_000L) } }

    /** Spans being written: shown at once, before the calendar catches up. */
    private val optimistic = MutableStateFlow<Map<String, Span?>>(emptyMap())

    private val _undo = MutableStateFlow<UndoLine?>(null)
    val undo: StateFlow<UndoLine?> = _undo

    private val _shift = MutableStateFlow<ShiftPreview?>(null)
    val shift: StateFlow<ShiftPreview?> = _shift

    private val inputs = combine(
        c.db.tasks().plannedFor(date),
        c.tasks.candidates,
        c.calendarService.day(date),
        c.calendarService.state,
        combine(c.db.shape().everyday(), c.db.shape().overrides(date), c.settings.settings) { e, o, s -> Triple(e, o, s) },
    ) { planned, cands, view, state, ev -> Inputs(planned, cands, view, state, ev.first, ev.second, ev.third.breathingRoom, ev.third.colourMap) }

    private data class Inputs(
        val planned: List<TaskEntity>, val candidates: List<TaskEntity>, val view: DayView?, val state: CalendarState,
        val everyday: List<EverydayBlockEntity>, val overrides: List<EverydayOverrideEntity>, val breathing: Boolean,
        val colours: Map<ColorKind, String>,
    )

    val ui: StateFlow<ShapeUi> = combine(inputs, optimistic, ticks) { i, opt, _ -> build(i, opt) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ShapeUi(date = date, isToday = isToday))

    private fun quickRef() = "quick:$date"
    /** The Quick ones share one block, so they share its colour. */
    private fun quickColour(quick: List<TaskEntity>): String? = quick.firstNotNullOfOrNull { it.colorKey }
    private fun isQuickTask(t: TaskEntity) = t.slot == null && t.effectiveSize == TaskSize.QUICK

    private fun build(i: Inputs, opt: Map<String, Span?>): ShapeUi {
        val events = i.view?.timed.orEmpty()
        val byRef = events.mapNotNull { e -> e.ledger?.sourceRef?.let { it to e } }.toMap()
        val fixed = events.filter { e -> e.ledger?.sourceRef?.let { it.startsWith("task:") || it.startsWith("quick:") } != true }
            .map { e -> FixedItem("e${e.event.eventId}", e.event.title, Span(toMin(e.start.toInstant()), toMin(e.end.toInstant())), e.event.colorKey, e.event.displayColor) }

        val live = i.planned.filter { it.status != TaskStatus.LET_GO }
        val blocks = ArrayList<BlockItem>()
        val tray = ArrayList<TrayItem>()
        // Single tasks.
        for (t in live.filterNot(::isQuickTask)) {
            val ref = "task:${t.id}"
            val ev = byRef[ref]
            val span = if (opt.containsKey(ref)) opt[ref]
            else ev?.let { Span(toMin(it.start.toInstant()), toMin(it.end.toInstant())) }
                ?: if (t.scheduledStart != null && t.scheduledEnd != null) Span(toMin(t.scheduledStart), toMin(t.scheduledEnd)) else null
            val title = t.slot?.let { "$it · ${t.title}" } ?: t.title
            if (span != null) blocks += BlockItem(ref, title, span, task = t, slot = t.slot, local = ev == null, colour = ColourPicker.block(t.colorKey, i.colours))
            else if (t.status == TaskStatus.OPEN) tray += TrayItem(ref, t.title, t.minutes, t.effectiveSize, t.slot != null, task = t)
        }
        // The Quick ones: one block, their sum rounded up to 15 (done ones don't shrink it).
        val quick = live.filter(::isQuickTask)
        if (quick.isNotEmpty()) {
            val len = ShapeMath.quickOnesMinutes(quick.map { it.minutes })
            val ref = quickRef()
            val ev = byRef[ref]
            val start = if (opt.containsKey(ref)) opt[ref]?.start
            else ev?.let { toMin(it.start.toInstant()) } ?: quick.firstNotNullOfOrNull { it.scheduledStart }?.let(::toMin)
            if (start != null) blocks += BlockItem(ref, "", Span(start, start + len), quick = quick, local = ev == null, colour = ColourPicker.block(quickColour(quick), i.colours))
            else if (quick.any { it.status == TaskStatus.OPEN }) tray += TrayItem(ref, "", len, TaskSize.QUICK, false, quickCount = quick.size)
        }
        // Other open tasks, after the day's own.
        i.candidates.filter { it.status == TaskStatus.OPEN && live.none { p -> p.id == it.id } }.take(12).forEach { t ->
            tray += TrayItem("task:${t.id}", t.title, t.minutes, t.effectiveSize, false, task = t)
        }
        tray.sortWith(compareBy({ !it.bigThree }, { it.task?.slot ?: 9 }, { !it.isQuick }))

        val everydayBlocks = i.everyday.map { EverydayBlock(it.id, it.name, it.minutes, it.windowStart, it.windowEnd, it.daysMask, it.enabled) }
        val overrides = i.overrides.map { EverydayOverride(it.blockId, it.start, it.skipped) }
        val placed = EverydayPlacer.place(everydayBlocks, date.dayOfWeek, fixed.map { Fixed(it.title, it.span) }, blocks.map { it.span }, overrides)
        val byId = i.everyday.associateBy { it.id }
        val everyday = placed.filter { !it.fromEvent }.map { p ->
            val b = byId[p.blockId]!!
            EverydayItem(p.blockId, p.name, p.span, Span(b.windowStart, b.windowEnd), p.clash, p.fromEvent)
        }
        val now = nowMin()
        val from = if (isToday) maxOf(ShapeMath.DAY_FROM, ShapeMath.roundUp(now)) else ShapeMath.DAY_FROM
        val summary = ShapeMath.summary(fixed.map { it.span } + everyday.map { it.span }, blocks.map { it.span }, from, ShapeMath.DAY_TO)
        return ShapeUi(
            loaded = true, date = date, isToday = isToday, nowMin = now,
            fixed = fixed, everyday = everyday, blocks = blocks.sortedBy { it.span.start }, tray = tray,
            canWrite = i.state.canWrite, placedMinutes = summary.plannedMinutes, freeMinutes = summary.freeMinutes,
            hasEveryday = i.everyday.any { it.enabled }, breathingRoom = i.breathing,
        )
    }

    // ---------- writing ----------

    private val writeLock = Mutex()
    /** Latest wanted span per ref (null = off the day). Conflates quick drags into one write. */
    private val pending = HashMap<String, Span?>()

    private fun want(ref: String, span: Span?) {
        synchronized(pending) { pending[ref] = span }
        optimistic.value = optimistic.value + (ref to span)
        viewModelScope.launch {
            writeLock.withLock {
                val has: Boolean
                val s: Span?
                synchronized(pending) { has = pending.containsKey(ref); s = pending.remove(ref) }
                if (has) write(ref, s)
            }
            // Only clear the optimistic value when nothing newer is waiting.
            val waiting = synchronized(pending) { pending.containsKey(ref) }
            if (!waiting) optimistic.value = optimistic.value - ref
        }
    }

    private suspend fun write(ref: String, span: Span?) {
        val canWrite = c.calendarService.writable()
        val s = c.settings.current()
        if (ref.startsWith("quick:")) {
            val quick = c.db.tasks().plannedForOnce(date).filter { it.status != TaskStatus.LET_GO && isQuickTask(it) }
            if (span == null || quick.isEmpty()) {
                c.calendarService.removeByRef(ref)
                quick.forEach { c.db.tasks().update(it.copy(calendarEventId = null, scheduledStart = null, scheduledEnd = null)) }
                return
            }
            val start = toInstant(span.start); val end = toInstant(span.end)
            var eventId: Long? = null
            if (canWrite) {
                // Titled only "Quick ones": no task names leave Orbit.
                val draft = EventDraft(c.appContext.getString(R.string.shape_quick_ones_event), start, end, colour = ColourPicker.block(quickColour(quick), s.colourMap),
                    reminderMinutes = ReminderRule.minutes(false, false, EventSource.QUICK, s.fallbackReminderMinutes))
                eventId = c.calendarService.add(draft, OrbitEventKind.BLOCK, EventSource.QUICK, ref)?.calendarEventId
            }
            quick.forEach { c.db.tasks().update(it.copy(calendarEventId = eventId, scheduledStart = start, scheduledEnd = end)) }
            return
        }
        val id = ref.removePrefix("task:").toLongOrNull() ?: return
        val t = c.db.tasks().byId(id) ?: return
        if (span == null) {
            c.calendarService.removeByRef(ref)
            c.db.tasks().update(t.copy(calendarEventId = null, scheduledStart = null, scheduledEnd = null))
            return
        }
        val start = toInstant(span.start); val end = toInstant(span.end)
        // Placing a task gives it this day.
        var fresh = t.copy(scheduledStart = start, scheduledEnd = end, plannedFor = date, suggestNext = false)
        if (canWrite) {
            val big3 = t.slot != null && t.plannedFor == date
            val draft = EventDraft(
                if (big3) "${t.slot} · ${t.title}" else t.title, start, end,
                colour = ColourPicker.block(t.colorKey, s.colourMap),
                reminderMinutes = ReminderRule.minutes(false, false, if (big3) EventSource.BIG3 else EventSource.TASK, s.fallbackReminderMinutes),
            )
            val row = c.calendarService.add(draft, OrbitEventKind.BLOCK, if (big3) EventSource.BIG3 else EventSource.TASK, ref)
            fresh = fresh.copy(calendarEventId = row?.calendarEventId)
        } else fresh = fresh.copy(calendarEventId = null)
        c.db.tasks().update(fresh)
        OrbitWidgetUpdater.update(c.appContext)
    }

    private fun currentSpan(ref: String): Span? = ui.value.blocks.firstOrNull { it.key == ref }?.span

    private fun lengthOf(ref: String): Int =
        ui.value.blocks.firstOrNull { it.key == ref }?.span?.minutes ?: ui.value.tray.firstOrNull { it.key == ref }?.minutes ?: 30

    /** A tray block dropped on the day, or a placed one moved: snaps to the quarter hour. */
    fun drop(ref: String, startMin: Int) {
        val len = ShapeMath.clampLength(lengthOf(ref))
        val start = ShapeMath.snap(startMin).coerceIn(ShapeMath.DAY_FROM, ShapeMath.DAY_TO - ShapeMath.STEP)
        val span = Span(start, start + len)
        val before = currentSpan(ref)
        if (before == span) return
        viewModelScope.launch {
            // A candidate from elsewhere joins this day first (a quick one then joins the Quick ones).
            val trayItem = ui.value.tray.firstOrNull { it.key == ref }
            if (trayItem?.task != null && trayItem.task.plannedFor != date) {
                val t = c.db.tasks().byId(trayItem.task.id) ?: return@launch
                c.db.tasks().update(t.copy(plannedFor = date, slot = null, suggestNext = false))
                // Undo puts it back where it came from, not just off the clock.
                val restore: suspend () -> Unit = {
                    c.db.tasks().byId(t.id)?.let { cur ->
                        c.db.tasks().update(cur.copy(plannedFor = t.plannedFor, slot = t.slot, suggestNext = t.suggestNext, scheduledStart = t.scheduledStart, scheduledEnd = t.scheduledEnd))
                    }
                }
                if (isQuickTask(t.copy(slot = null))) {
                    val q = quickRef()
                    val qBefore = currentSpan(q)
                    if (qBefore == null) placeWithUndo(q, span, null, restore)
                    else { want(q, qBefore); _undo.value = UndoLine(R.string.shape_snack_placed) { restore() } }
                    return@launch
                }
                placeWithUndo(ref, span, before, restore)
                return@launch
            }
            placeWithUndo(ref, span, before)
        }
    }

    private fun placeWithUndo(ref: String, span: Span?, before: Span?, restore: (suspend () -> Unit)? = null) {
        want(ref, span)
        val msg = when {
            span == null -> R.string.shape_snack_tray
            before == null -> R.string.shape_snack_placed
            else -> R.string.shape_snack_moved
        }
        _undo.value = UndoLine(msg) {
            if (restore == null) want(ref, before)
            else {
                // Write the old time first, then hand the task back to where it was.
                synchronized(pending) { pending.remove(ref) }
                writeLock.withLock { write(ref, before) }
                optimistic.value = optimistic.value - ref
                restore()
            }
        }
    }

    /** Bottom handle: 15 min to 8 h. */
    fun resize(ref: String, lengthMin: Int) {
        val before = currentSpan(ref) ?: return
        val len = ShapeMath.clampLength(ShapeMath.snap(lengthMin))
        val span = Span(before.start, before.start + len)
        if (span == before) return
        if (!ref.startsWith("quick:")) viewModelScope.launch {
            c.db.tasks().byId(ref.removePrefix("task:").toLong())?.let { c.db.tasks().update(it.copy(estimateMin = len, sizeConfirmed = true)) }
        }
        want(ref, span)
        _undo.value = UndoLine(R.string.shape_snack_resized) {
            if (!ref.startsWith("quick:")) c.db.tasks().byId(ref.removePrefix("task:").toLong())?.let { c.db.tasks().update(it.copy(estimateMin = before.minutes)) }
            want(ref, before)
        }
    }

    /** Dragged back to the tray, or "Back to tray": its time goes, the task stays. */
    fun backToTray(ref: String) { val before = currentSpan(ref) ?: return; placeWithUndo(ref, null, before) }

    /** TalkBack: earlier/later by 15 minutes. */
    fun nudge(ref: String, byMin: Int) { currentSpan(ref)?.let { drop(ref, it.start + byMin) } }
    fun nudgeLength(ref: String, byMin: Int) { currentSpan(ref)?.let { resize(ref, it.minutes + byMin) } }

    /** TalkBack / tap-to-place: the first free quarter hour from now (today) or 09:00. */
    fun placeNextFree(ref: String) {
        val len = lengthOf(ref)
        val from = if (isToday) maxOf(ShapeMath.DAY_FROM, ShapeMath.roundUp(nowMin())) else 9 * 60
        val start = ShapeMath.nearestFree(from, len, ui.value.busySpans(ref), from = from) ?: from
        drop(ref, start)
    }

    /** "Exact time" through the existing BlockSheet. */
    fun setExact(ref: String, startMin: Int, lengthMin: Int) {
        val before = currentSpan(ref)
        val span = Span(startMin, startMin + ShapeMath.clampLength(lengthMin))
        placeWithUndo(ref, span, before)
    }

    /** Colour for a placed block. Kept on the task, so it stays wherever the block goes; its calendar event follows. */
    fun setColour(ref: String, colour: CalColour) = viewModelScope.launch {
        writeLock.withLock {
            if (ref.startsWith("quick:")) {
                c.db.tasks().plannedForOnce(date).filter { isQuickTask(it) }.forEach { c.db.tasks().update(it.copy(colorKey = colour.key)) }
            } else ref.removePrefix("task:").toLongOrNull()?.let { c.db.tasks().byId(it) }?.let { c.db.tasks().update(it.copy(colorKey = colour.key)) }
        }
        currentSpan(ref)?.let { want(ref, it) }
    }

    fun complete(task: TaskEntity) = viewModelScope.launch {
        c.db.tasks().byId(task.id)?.let { c.tasks.toggle(it) }
        OrbitWidgetUpdater.update(c.appContext)
    }

    fun undoLast() { val u = _undo.value ?: return; _undo.value = null; viewModelScope.launch { u.undo() } }
    fun undoGone() { _undo.value = null }

    // ---------- everyday blocks on this day only ----------

    fun moveEveryday(blockId: Long, startMin: Int) = viewModelScope.launch {
        val before = c.db.shape().overridesOnce(date).firstOrNull { it.blockId == blockId }
        c.db.shape().upsertOverride(EverydayOverrideEntity(blockId, date, start = ShapeMath.snap(startMin), skipped = false))
        _undo.value = UndoLine(R.string.shape_snack_moved) { c.db.shape().upsertOverride(before ?: EverydayOverrideEntity(blockId, date)) }
    }

    fun skipEveryday(blockId: Long) = viewModelScope.launch {
        val before = c.db.shape().overridesOnce(date).firstOrNull { it.blockId == blockId }
        c.db.shape().upsertOverride(EverydayOverrideEntity(blockId, date, start = null, skipped = true))
        _undo.value = UndoLine(R.string.shape_snack_everyday_off) { c.db.shape().upsertOverride(before ?: EverydayOverrideEntity(blockId, date)) }
    }

    // ---------- Shift the rest (§5.7) ----------

    fun previewShift() {
        val u = ui.value
        val open = u.blocks.filter { !it.done }
        val ids = open.mapIndexed { i, b -> b.key to i.toLong() }.toMap()
        val blocks = u.blocks.map { b -> DayShifter.Block(ids[b.key] ?: -1L - u.blocks.indexOf(b), b.span, b.done) }
        val result = DayShifter.shift(blocks, u.fixed.map { it.span } + u.everyday.map { it.span }, u.nowMin, breathing = if (u.breathingRoom) ShapeMath.BREATHING else 0)
        val titles = open.associate { (ids[it.key] ?: 0L) to it.key }
        _shift.value = ShiftPreview(result, titles)
    }

    fun cancelShift() { _shift.value = null }

    /** "Move them": everything at once, one Undo. */
    fun applyShift() {
        val p = _shift.value ?: return
        _shift.value = null
        val before = HashMap<String, Span?>()
        p.result.moves.forEach { (id, span) -> p.titles[id]?.let { ref -> before[ref] = currentSpan(ref); want(ref, span) } }
        p.result.tray.forEach { id -> p.titles[id]?.let { ref -> before[ref] = currentSpan(ref); want(ref, null) } }
        _undo.value = UndoLine(R.string.shape_snack_shifted) { before.forEach { (ref, s) -> want(ref, s) } }
    }

    fun breathingRoom(on: Boolean) = viewModelScope.launch { c.settings.update { it.copy(breathingRoom = on) } }
}

private suspend fun com.gurnoor.orbit.data.CalendarService.writable(): Boolean = state.first().canWrite
