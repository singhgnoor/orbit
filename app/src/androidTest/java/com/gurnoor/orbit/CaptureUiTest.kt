package com.gurnoor.orbit

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gurnoor.orbit.capture.CaptureActions
import com.gurnoor.orbit.capture.CaptureScreen
import com.gurnoor.orbit.capture.ChipState
import com.gurnoor.orbit.domain.CalColour
import com.gurnoor.orbit.domain.CalendarOffer
import com.gurnoor.orbit.domain.CaptureMachine
import com.gurnoor.orbit.domain.CaptureMachine.Effect
import com.gurnoor.orbit.domain.CaptureMachine.Event
import com.gurnoor.orbit.domain.CaptureMachine.State
import com.gurnoor.orbit.domain.CaptureMode
import com.gurnoor.orbit.domain.ColorKind
import com.gurnoor.orbit.domain.Confidence
import com.gurnoor.orbit.domain.EventKind
import com.gurnoor.orbit.domain.ParsedDump
import com.gurnoor.orbit.ui.theme.OrbitTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.LocalTime

/** QUICK_CAPTURE_SPEC §9 Compose tests: the sheet driven by the real CaptureMachine. No database, no mic. */
@RunWith(AndroidJUnit4::class)
class CaptureUiTest {
    @get:Rule val rule = createComposeRule()

    private val sample = ParsedDump("CS101 quiz", EventKind.MARKER, LocalDate.of(2026, 11, 10), LocalTime.of(10, 0), 60, false, ColorKind.EXAM, Confidence.HIGH)

    /** Hosts the sheet on the real machine; records saves. */
    private class Host(mode: CaptureMode) {
        var session by mutableStateOf(CaptureMachine.start(mode, hasMic = true, isLocked = false, unlockedSinceBoot = true).session)
        val saves = mutableListOf<Effect.Save>()
        fun send(e: Event) {
            val step = CaptureMachine.reduce(session, e)
            session = step.session
            saves += step.effects.filterIsInstance<Effect.Save>()
        }
        val actions = CaptureActions(
            onDismiss = { send(Event.Dismiss) }, onTypeInstead = { send(Event.TypeInstead) }, onTapMic = { send(Event.TapMic) },
            onTextChanged = { send(Event.TextChanged(it)) }, onSubmit = { send(Event.Submit) }, onUndo = { send(Event.Undo) },
        )
    }

    private fun show(h: Host, locked: Boolean = false, chip: ChipState = ChipState()) = rule.setContent {
        OrbitTheme { CaptureScreen(h.session.state, locked, true, 0f, chip, closing = false, onExited = {}, actions = h.actions) }
    }

    @Test fun sampleSentenceThenSavedShowsTextAndVoiceMeta() {
        val h = Host(CaptureMode.VOICE)
        show(h)
        h.send(Event.Partial("CS101 quiz tomorrow at 10"))
        rule.onNodeWithTag("qc-transcript").assertIsDisplayed()
        h.send(Event.Final("CS101 quiz tomorrow at 10 — revise the lab slides before"))
        rule.onNodeWithTag("qc-saved-text").assertIsDisplayed()
        rule.onNodeWithText("Just now · voice").assertIsDisplayed()
        assertEquals(1, h.saves.size)
    }

    @Test fun typeInsteadKeepsWordsAndEnterSaves() {
        val h = Host(CaptureMode.VOICE)
        show(h)
        h.send(Event.Partial("ask the library"))
        rule.onNodeWithTag("qc-type-instead").performClick()
        rule.onNodeWithText("ask the library").assertIsDisplayed()
        rule.onNodeWithTag("qc-input").performTextInput(" about the portal")
        rule.onNodeWithTag("qc-save").performClick()
        assertEquals(1, h.saves.size)
        rule.onNodeWithTag("qc-saved").assertIsDisplayed()
    }

    @Test fun nothingHeardShowsTypeItInstead() {
        val h = Host(CaptureMode.VOICE)
        show(h)
        h.send(Event.NothingHeard)
        rule.onNodeWithText("Type it instead?").assertIsDisplayed()
    }

    @Test fun dismissMidSentenceSaves() {
        val h = Host(CaptureMode.VOICE)
        show(h)
        h.send(Event.Partial("half a thought"))
        h.send(Event.Dismiss)
        assertEquals(listOf(Effect.Save("half a thought", true)), h.saves)
    }

    @Test fun lockedShowsLaterNoteAndWriteOnlyLineButNoChip() {
        val h = Host(CaptureMode.VOICE)
        h.session = h.session.copy(state = State.Saved("CS101 quiz tomorrow at 10", true, CalendarOffer.Later(sample)))
        show(h, locked = true)
        rule.onNodeWithTag("qc-later").assertIsDisplayed()
        rule.onNodeWithTag("qc-locked-line").assertIsDisplayed()
        rule.onNodeWithText("Saved · phone stays locked".uppercase()).assertIsDisplayed()
        rule.onNodeWithTag("qc-chip").assertDoesNotExist()
    }

    @Test fun chipAddedShowsOnYourCalendar() {
        val h = Host(CaptureMode.VOICE)
        h.session = h.session.copy(state = State.Saved("CS101 quiz tomorrow at 10", true, CalendarOffer.Chip(sample, CalColour.BANANA)))
        var chip by mutableStateOf(ChipState())
        rule.setContent { OrbitTheme { CaptureScreen(h.session.state, false, true, 0f, chip, closing = false, onExited = {}, actions = h.actions) } }
        rule.onNodeWithTag("qc-chip-add").assertIsDisplayed()
        chip = ChipState(ledgerId = 1L)
        rule.onNodeWithTag("qc-chip-added").assertIsDisplayed()
        chip = ChipState()
        rule.onNodeWithTag("qc-chip-add").assertIsDisplayed()
    }

}
