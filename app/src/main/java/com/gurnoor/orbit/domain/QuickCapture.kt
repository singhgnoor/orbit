package com.gurnoor.orbit.domain

/**
 * Quick capture (QUICK_CAPTURE_SPEC §5). Pure Kotlin: the capture sheet renders from
 * [CaptureMachine], the calendar line comes from [CalendarOffer.decide], and the listening
 * rules (segments, 1.5 s pause, 6 s nothing heard) live in [ListenRules] / [Transcript].
 */

enum class CaptureMode { VOICE, TYPE }

enum class TypingReason { USER_CHOSE, NOTHING_HEARD, SPEECH_UNAVAILABLE, NO_MIC_PERMISSION }

enum class BlockedReason { NOT_UNLOCKED_SINCE_BOOT, MIC_NEEDS_SETUP_LOCKED }

enum class SpeechFailure { NO_MATCH, NETWORK, CLIENT, BUSY, PERMISSION }

/** What the Saved state shows under the thought. */
sealed interface CalendarOffer {
    data object None : CalendarOffer
    /** Locked: a quiet note; the app asks later (sets calendarOfferPending). */
    data class Later(val parsed: ParsedDump) : CalendarOffer
    /** Unlocked with an Orbit calendar: the dashed "+ Add to calendar" chip. */
    data class Chip(val parsed: ParsedDump, val colour: CalColour) : CalendarOffer

    /** [pending] = set DumpItem.calendarOfferPending so C1 asks the next time the Dump tab opens. */
    data class Decision(val offer: CalendarOffer, val pending: Boolean)

    companion object {
        /**
         * [canWrite] = calendar permission and an Orbit calendar (or the debug fake). While locked
         * without that, nothing is promised: the app couldn't ask later either.
         */
        fun decide(parsed: ParsedDump?, isLocked: Boolean, canWrite: Boolean, colourMap: Map<ColorKind, String> = emptyMap()): Decision = when {
            parsed == null -> Decision(None, pending = false)
            !canWrite -> Decision(None, pending = false)
            isLocked -> Decision(Later(parsed), pending = true)
            parsed.kind == EventKind.DEADLINE -> Decision(None, pending = true)
            else -> Decision(Chip(parsed, ColourPicker.colourFor(parsed.colorKind, colourMap)), pending = false)
        }
    }
}

object CaptureMachine {

    sealed interface State {
        /** [prefix] = typed text kept when switching back to the mic; [partial] = this session's words so far. */
        data class Listening(val prefix: String = "", val partial: String = "") : State {
            val text: String get() = join(prefix, partial)
        }
        data class Typing(val text: String, val reason: TypingReason) : State
        data class Saved(val text: String, val byVoice: Boolean, val offer: CalendarOffer = CalendarOffer.None) : State
        data class Blocked(val reason: BlockedReason) : State
        data object Closed : State
    }

    sealed interface Event {
        data class Partial(val text: String) : Event
        data class Final(val text: String) : Event
        data object NothingHeard : Event
        data class SpeechFailed(val kind: SpeechFailure) : Event
        /** "Type instead", or a tap on the transcript. */
        data object TypeInstead : Event
        /** In Listening: "I'm done", save what's there. In Typing: back to listening. */
        data object TapMic : Event
        data object MicGranted : Event
        data class TextChanged(val text: String) : Event
        data object Submit : Event
        data object Dismiss : Event
        data object Undo : Event
        data object Touch : Event
        data object AutoCloseElapsed : Event
        data class OfferReady(val offer: CalendarOffer) : Event
    }

    sealed interface Effect {
        data object StartListening : Effect
        data object StopListening : Effect
        data class Save(val text: String, val byVoice: Boolean) : Effect
        /** Remove the saved thought (and its event, if one was added). */
        data object UndoSave : Effect
        data object ScheduleAutoClose : Effect
        data object CancelAutoClose : Effect
    }

    /**
     * [saved] guards the one save per session; [touched] = a touch in Saved (auto-close is off for good).
     * [hasMic] decides whether the mic button may switch Typing back to Listening.
     */
    data class Session(val state: State, val hasMic: Boolean, val saved: Boolean = false, val touched: Boolean = false)

    data class Step(val session: Session, val effects: List<Effect> = emptyList())

    const val AUTO_CLOSE_MS = 1800L

    fun start(mode: CaptureMode, hasMic: Boolean, isLocked: Boolean, unlockedSinceBoot: Boolean): Step {
        val state: State = when {
            !unlockedSinceBoot -> State.Blocked(BlockedReason.NOT_UNLOCKED_SINCE_BOOT)
            mode == CaptureMode.TYPE -> State.Typing("", TypingReason.USER_CHOSE)
            !hasMic && isLocked -> State.Blocked(BlockedReason.MIC_NEEDS_SETUP_LOCKED)
            !hasMic -> State.Typing("", TypingReason.NO_MIC_PERMISSION)
            else -> State.Listening()
        }
        return Step(Session(state, hasMic), if (state is State.Listening) listOf(Effect.StartListening) else emptyList())
    }

    fun reduce(s: Session, e: Event): Step {
        val st = s.state
        return when (st) {
            is State.Listening -> listening(s, st, e)
            is State.Typing -> typing(s, st, e)
            is State.Saved -> saved(s, st, e)
            is State.Blocked -> when (e) {
                Event.TypeInstead -> Step(s.copy(state = State.Typing("", TypingReason.USER_CHOSE)))
                Event.Dismiss -> Step(s.copy(state = State.Closed))
                else -> Step(s)
            }
            State.Closed -> Step(s)
        }
    }

    private fun listening(s: Session, st: State.Listening, e: Event): Step = when (e) {
        is Event.Partial -> Step(s.copy(state = st.copy(partial = clean(e.text))))
        is Event.Final -> {
            val text = join(st.prefix, clean(e.text))
            if (text.isBlank()) Step(s.copy(state = State.Typing(st.prefix, TypingReason.NOTHING_HEARD)))
            else save(s, text, byVoice = true, stop = false)
        }
        Event.NothingHeard -> Step(s.copy(state = State.Typing(st.text, TypingReason.NOTHING_HEARD)))
        is Event.SpeechFailed -> {
            val reason = if (e.kind == SpeechFailure.PERMISSION) TypingReason.NO_MIC_PERMISSION
            else if (e.kind == SpeechFailure.NO_MATCH) TypingReason.NOTHING_HEARD else TypingReason.SPEECH_UNAVAILABLE
            Step(s.copy(state = State.Typing(st.text, reason), hasMic = s.hasMic && reason != TypingReason.NO_MIC_PERMISSION))
        }
        Event.TypeInstead -> Step(s.copy(state = State.Typing(st.text, TypingReason.USER_CHOSE)), listOf(Effect.StopListening))
        Event.TapMic ->
            if (st.text.isBlank()) Step(s.copy(state = State.Typing("", TypingReason.NOTHING_HEARD)), listOf(Effect.StopListening))
            else save(s, st.text, byVoice = true, stop = true)
        Event.Dismiss -> close(s, st.text, byVoice = true, stop = true)
        else -> Step(s)
    }

    private fun typing(s: Session, st: State.Typing, e: Event): Step = when (e) {
        is Event.TextChanged -> Step(s.copy(state = st.copy(text = e.text)))
        Event.Submit -> if (st.text.isBlank()) Step(s) else save(s, st.text.trim(), byVoice = false, stop = false)
        Event.TapMic -> if (!s.hasMic) Step(s) else Step(s.copy(state = State.Listening(prefix = st.text.trim())), listOf(Effect.StartListening))
        Event.MicGranted -> Step(s.copy(state = State.Listening(prefix = st.text.trim()), hasMic = true), listOf(Effect.StartListening))
        Event.Dismiss -> close(s, st.text, byVoice = false, stop = false)
        else -> Step(s)
    }

    private fun saved(s: Session, st: State.Saved, e: Event): Step = when (e) {
        is Event.OfferReady -> Step(s.copy(state = st.copy(offer = e.offer)))
        Event.Touch -> if (s.touched) Step(s) else Step(s.copy(touched = true), listOf(Effect.CancelAutoClose))
        Event.AutoCloseElapsed -> if (s.touched) Step(s) else Step(s.copy(state = State.Closed))
        Event.Undo -> Step(s.copy(state = State.Closed), listOf(Effect.CancelAutoClose, Effect.UndoSave))
        Event.Dismiss -> Step(s.copy(state = State.Closed), listOf(Effect.CancelAutoClose))
        else -> Step(s)
    }

    private fun save(s: Session, text: String, byVoice: Boolean, stop: Boolean): Step {
        val effects = buildList {
            if (stop) add(Effect.StopListening)
            if (!s.saved) add(Effect.Save(text, byVoice))
            add(Effect.ScheduleAutoClose)
        }
        return Step(s.copy(state = State.Saved(text, byVoice), saved = true), effects)
    }

    /** A thought is never lost: closing with words in it saves them (once). */
    private fun close(s: Session, text: String, byVoice: Boolean, stop: Boolean): Step {
        val effects = buildList {
            if (stop) add(Effect.StopListening)
            if (text.isNotBlank() && !s.saved) add(Effect.Save(text.trim(), byVoice))
        }
        return Step(s.copy(state = State.Closed, saved = s.saved || text.isNotBlank()), effects)
    }

    fun join(a: String, b: String): String = listOf(a.trim(), b.trim()).filter { it.isNotEmpty() }.joinToString(" ")

    /** QC0: on-device alternatives sometimes end in stray backslashes. */
    fun clean(t: String): String = t.trim().trimEnd('\\').trim()
}

/**
 * The listening rules (QC0 + docs/notes/k-capture-speech.md). Engines end each utterance
 * after ~0.5 s, so their finals are segments; our own timer decides when the thought is done.
 */
object ListenRules {
    const val PAUSE_MS = 1500L
    const val NOTHING_HEARD_MS = 6000L
    /** Errors before ready are ignored if a ready follows within this window. */
    const val PRE_READY_GRACE_MS = 500L

    enum class Decision { KEEP, FINISH, NOTHING_HEARD }

    /** [readyAt] = first ready of the session; [lastWordsAt] = the last time new words arrived (null = none yet). */
    fun decide(now: Long, readyAt: Long?, lastWordsAt: Long?): Decision = when {
        readyAt == null -> Decision.KEEP
        lastWordsAt == null -> if (now - readyAt >= NOTHING_HEARD_MS) Decision.NOTHING_HEARD else Decision.KEEP
        now - lastWordsAt >= PAUSE_MS -> Decision.FINISH
        else -> Decision.KEEP
    }

    // android.speech.SpeechRecognizer error codes.
    private const val NETWORK_TIMEOUT = 1
    private const val NETWORK = 2
    private const val AUDIO = 3
    private const val SERVER = 4
    private const val CLIENT = 5
    private const val SPEECH_TIMEOUT = 6
    private const val NO_MATCH = 7
    private const val BUSY = 8
    private const val PERMISSIONS = 9
    private const val TOO_MANY = 10
    private const val SERVER_DISCONNECTED = 11
    private const val LANG_NOT_SUPPORTED = 12
    private const val LANG_UNAVAILABLE = 13

    fun failure(code: Int): SpeechFailure = when (code) {
        NO_MATCH, SPEECH_TIMEOUT -> SpeechFailure.NO_MATCH
        NETWORK_TIMEOUT, NETWORK, SERVER, TOO_MANY, SERVER_DISCONNECTED -> SpeechFailure.NETWORK
        BUSY -> SpeechFailure.BUSY
        PERMISSIONS -> SpeechFailure.PERMISSION
        else -> SpeechFailure.CLIENT
    }

    /** "Nothing yet" from the engine: keep listening until our own 6 s rule decides. */
    fun isQuietEnd(code: Int): Boolean = code == NO_MATCH || code == SPEECH_TIMEOUT

    /** Worth one retry on the other engine (server side, or the language isn't there). */
    fun worthOtherEngine(code: Int): Boolean =
        code in setOf(NETWORK_TIMEOUT, NETWORK, SERVER, TOO_MANY, SERVER_DISCONNECTED, LANG_NOT_SUPPORTED, LANG_UNAVAILABLE, AUDIO, CLIENT)
}

/** Joins engine segments into one thought: done segments + the current partial. */
class Transcript {
    private val segments = mutableListOf<String>()
    private var partial = ""

    /** Returns true when the words actually changed (counts as "new words" for the pause timer). */
    fun partial(t: String): Boolean {
        val c = CaptureMachine.clean(t)
        if (c == partial) return false
        partial = c
        return c.isNotEmpty()
    }

    /** An engine final: becomes a done segment (falls back to the last partial when empty). */
    fun segment(t: String): Boolean {
        val c = CaptureMachine.clean(t).ifEmpty { partial }
        val changed = c != partial
        if (c.isNotEmpty()) segments += c
        partial = ""
        return changed && c.isNotEmpty()
    }

    val text: String get() = (segments + partial).filter { it.isNotEmpty() }.joinToString(" ")
    val isEmpty: Boolean get() = text.isEmpty()
}
