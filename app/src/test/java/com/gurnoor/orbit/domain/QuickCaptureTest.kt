package com.gurnoor.orbit.domain

import com.gurnoor.orbit.domain.CaptureMachine.Effect
import com.gurnoor.orbit.domain.CaptureMachine.Event
import com.gurnoor.orbit.domain.CaptureMachine.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class CaptureMachineTest {

    /** Runs events from a start and records every effect. */
    private class Run(start: CaptureMachine.Step) {
        var session = start.session
        val effects = start.effects.toMutableList()
        fun send(vararg es: Event): Run {
            es.forEach { e -> CaptureMachine.reduce(session, e).also { session = it.session; effects += it.effects } }
            return this
        }
        val state get() = session.state
        val saves get() = effects.filterIsInstance<Effect.Save>()
    }

    private fun voice(hasMic: Boolean = true, locked: Boolean = false) =
        Run(CaptureMachine.start(CaptureMode.VOICE, hasMic, locked, unlockedSinceBoot = true))

    @Test fun startStates() {
        assertEquals(State.Listening(), voice().state)
        assertTrue(Effect.StartListening in voice().effects)
        assertEquals(State.Typing("", TypingReason.NO_MIC_PERMISSION), voice(hasMic = false).state)
        assertEquals(State.Blocked(BlockedReason.MIC_NEEDS_SETUP_LOCKED), voice(hasMic = false, locked = true).state)
        assertEquals(
            State.Blocked(BlockedReason.NOT_UNLOCKED_SINCE_BOOT),
            CaptureMachine.start(CaptureMode.VOICE, true, true, unlockedSinceBoot = false).session.state,
        )
        assertEquals(State.Typing("", TypingReason.USER_CHOSE), CaptureMachine.start(CaptureMode.TYPE, true, false, true).session.state)
    }

    @Test fun partialThenFinalSavesOnce() {
        val r = voice().send(Event.Partial("CS101 quiz"), Event.Final("CS101 quiz tomorrow at 10"))
        assertEquals(listOf(Effect.Save("CS101 quiz tomorrow at 10", true)), r.saves)
        assertTrue(r.state is State.Saved)
        assertTrue(Effect.ScheduleAutoClose in r.effects)
    }

    @Test fun noMatchKeepsPartial() {
        val r = voice().send(Event.Partial("ask the library"), Event.NothingHeard)
        assertEquals(State.Typing("ask the library", TypingReason.NOTHING_HEARD), r.state)
        assertTrue(r.saves.isEmpty())
    }

    @Test fun networkErrorFallsBackToTyping() {
        val r = voice().send(Event.Partial("half a"), Event.SpeechFailed(SpeechFailure.NETWORK))
        assertEquals(State.Typing("half a", TypingReason.SPEECH_UNAVAILABLE), r.state)
    }

    @Test fun dismissWithPartialSavesOnce_blankSavesNothing() {
        val r = voice().send(Event.Partial("mid sentence"), Event.Dismiss)
        assertEquals(State.Closed, r.state)
        assertEquals(1, r.saves.size)
        assertTrue(Effect.StopListening in r.effects)
        assertTrue(voice().send(Event.Dismiss).saves.isEmpty())
    }

    @Test fun finalThenDismissStillOneSave() {
        val r = voice().send(Event.Final("one thought"), Event.Dismiss, Event.Dismiss)
        assertEquals(1, r.saves.size)
        assertEquals(State.Closed, r.state)
    }

    @Test fun doubleEnterOneSave() {
        val r = Run(CaptureMachine.start(CaptureMode.TYPE, true, false, true))
            .send(Event.TextChanged("buy milk"), Event.Submit, Event.Submit, Event.Dismiss)
        assertEquals(listOf(Effect.Save("buy milk", false)), r.saves)
    }

    @Test fun typingThenMicAppendsSpeech() {
        val r = Run(CaptureMachine.start(CaptureMode.TYPE, true, false, true))
            .send(Event.TextChanged("call home"), Event.TapMic)
        assertEquals(State.Listening(prefix = "call home"), r.state)
        r.send(Event.Partial("on sunday"), Event.Final("on sunday at 9"))
        assertEquals(listOf(Effect.Save("call home on sunday at 9", true)), r.saves)
    }

    @Test fun typeInsteadKeepsWordsAndStops() {
        val r = voice().send(Event.Partial("revise notes"), Event.TypeInstead)
        assertEquals(State.Typing("revise notes", TypingReason.USER_CHOSE), r.state)
        assertTrue(Effect.StopListening in r.effects)
    }

    @Test fun tapMicWhileListeningSavesWhatsThere() {
        val r = voice().send(Event.Partial("done talking"), Event.TapMic)
        assertEquals(listOf(Effect.Save("done talking", true)), r.saves)
        assertTrue(Effect.StopListening in r.effects)
    }

    @Test fun undoDeletesOnce() {
        val r = voice().send(Event.Final("oops"), Event.Undo, Event.Undo)
        assertEquals(1, r.effects.count { it == Effect.UndoSave })
        assertEquals(State.Closed, r.state)
    }

    @Test fun autoCloseOnlyWithoutTouch() {
        assertEquals(State.Closed, voice().send(Event.Final("x"), Event.AutoCloseElapsed).state)
        val touched = voice().send(Event.Final("x"), Event.Touch, Event.AutoCloseElapsed)
        assertTrue(touched.state is State.Saved)
        assertTrue(Effect.CancelAutoClose in touched.effects)
    }

    @Test fun micHiddenWithoutPermission_grantSwitchesToVoice() {
        val r = voice(hasMic = false).send(Event.TextChanged("typed"), Event.TapMic)
        assertEquals(State.Typing("typed", TypingReason.NO_MIC_PERMISSION), r.state)
        r.send(Event.MicGranted)
        assertEquals(State.Listening(prefix = "typed"), r.state)
        assertTrue(r.effects.count { it == Effect.StartListening } == 1)
    }

    @Test fun lockedWithoutMicCanType() {
        val r = voice(hasMic = false, locked = true).send(Event.TypeInstead, Event.TextChanged("hi"), Event.Submit)
        assertEquals(1, r.saves.size)
    }

    @Test fun eventsAfterCloseAreIgnored() {
        val r = voice().send(Event.Dismiss, Event.Final("late words"))
        assertEquals(State.Closed, r.state)
        assertTrue(r.saves.isEmpty())
    }

    @Test fun trailingBackslashesTrimmed() {
        assertEquals("cs101 quiz", CaptureMachine.clean("cs101 quiz\\\\ "))
    }
}

class CalendarOfferTest {
    private val parsed = ParsedDump("CS101 quiz", EventKind.MARKER, LocalDate.of(2026, 11, 10), LocalTime.of(10, 0), 60, false, ColorKind.EXAM, Confidence.HIGH)

    @Test fun locked_later_pending() {
        val d = CalendarOffer.decide(parsed, isLocked = true, canWrite = true)
        assertEquals(CalendarOffer.Later(parsed), d.offer); assertTrue(d.pending)
    }

    @Test fun unlocked_chip_withColour() {
        val d = CalendarOffer.decide(parsed, isLocked = false, canWrite = true)
        assertEquals(CalendarOffer.Chip(parsed, ColourPicker.colourFor(ColorKind.EXAM)), d.offer); assertFalse(d.pending)
        val custom = CalendarOffer.decide(parsed, false, true, mapOf(ColorKind.EXAM to CalColour.SAGE.key))
        assertEquals(CalColour.SAGE, (custom.offer as CalendarOffer.Chip).colour)
    }

    @Test fun noOrbitCalendar_none() {
        assertEquals(CalendarOffer.Decision(CalendarOffer.None, false), CalendarOffer.decide(parsed, false, canWrite = false))
        assertEquals(CalendarOffer.Decision(CalendarOffer.None, false), CalendarOffer.decide(parsed, true, canWrite = false))
    }

    @Test fun deadline_none_pending() {
        val d = CalendarOffer.decide(parsed.copy(kind = EventKind.DEADLINE), false, true)
        assertEquals(CalendarOffer.None, d.offer); assertTrue(d.pending)
    }

    @Test fun noDateOrTime_none() {
        val p = DumpParser.parse("buy milk", LocalDateTime.of(2026, 11, 9, 7, 42), DayClock())
        assertEquals(CalendarOffer.Decision(CalendarOffer.None, false), CalendarOffer.decide(p, false, true))
    }
}

class ListenRulesTest {
    @Test fun pauseAfterWordsFinishes() {
        assertEquals(ListenRules.Decision.KEEP, ListenRules.decide(now = 2_000, readyAt = 0, lastWordsAt = 1_000))
        assertEquals(ListenRules.Decision.FINISH, ListenRules.decide(now = 2_500, readyAt = 0, lastWordsAt = 1_000))
    }

    @Test fun continuousWordsKeepListening() {
        var last = 0L
        for (t in 0L..10_000L step 400) { last = t; assertEquals(ListenRules.Decision.KEEP, ListenRules.decide(t, 0, last)) }
    }

    @Test fun nothingIn6sIsNoMatch() {
        assertEquals(ListenRules.Decision.KEEP, ListenRules.decide(5_999, 0, null))
        assertEquals(ListenRules.Decision.NOTHING_HEARD, ListenRules.decide(6_000, 0, null))
        assertEquals(ListenRules.Decision.KEEP, ListenRules.decide(60_000, null, null))
    }

    @Test fun errorMapping() {
        assertEquals(SpeechFailure.NO_MATCH, ListenRules.failure(7))
        assertEquals(SpeechFailure.NO_MATCH, ListenRules.failure(6))
        assertEquals(SpeechFailure.NETWORK, ListenRules.failure(2))
        assertEquals(SpeechFailure.NETWORK, ListenRules.failure(11))
        assertEquals(SpeechFailure.BUSY, ListenRules.failure(8))
        assertEquals(SpeechFailure.PERMISSION, ListenRules.failure(9))
        assertEquals(SpeechFailure.CLIENT, ListenRules.failure(13))
        assertTrue(ListenRules.worthOtherEngine(13))
        assertFalse(ListenRules.worthOtherEngine(7))
    }

    @Test fun transcriptJoinsSegments() {
        val t = Transcript()
        assertTrue(t.partial("CS101 quiz"))
        assertFalse(t.partial("CS101 quiz"))
        t.segment("CS101 quiz tomorrow at 10")
        t.partial("revise the lab")
        assertEquals("CS101 quiz tomorrow at 10 revise the lab", t.text)
        t.segment("")
        assertEquals("CS101 quiz tomorrow at 10 revise the lab", t.text)
    }
}
