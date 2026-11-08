package com.gurnoor.orbit

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gurnoor.orbit.data.DefaultAnchors
import com.gurnoor.orbit.data.MoodEntryEntity
import com.gurnoor.orbit.domain.AnchorStatus
import com.gurnoor.orbit.domain.LogMode
import com.gurnoor.orbit.domain.Mood
import com.gurnoor.orbit.ui.screens.log.AnchorUi
import com.gurnoor.orbit.ui.screens.log.EveningLog
import com.gurnoor.orbit.ui.screens.log.LogActions
import com.gurnoor.orbit.ui.screens.log.LogUi
import com.gurnoor.orbit.ui.screens.log.SealedScreen
import com.gurnoor.orbit.ui.theme.OrbitTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDate

/** Stateless screens driven by an in-memory state holder (never touches orbit.db). */
@RunWith(AndroidJUnit4::class)
class LogUiTest {
    @get:Rule val rule = createComposeRule()

    private val today = LocalDate.of(2026, 11, 8)
    private fun anchor(id: Long, h: com.gurnoor.orbit.data.HabitEntity, done: Boolean = false) =
        AnchorUi(h.copy(id = id), AnchorStatus.Day(h.target, manual = if (done) h.target else 0), null, null)

    private fun baseUi(mood: Mood? = null, sealed: Boolean = false) = LogUi(
        loaded = true, today = today, mode = LogMode.EVENING,
        anchors = listOf(anchor(1, DefaultAnchors.meditate), anchor(2, DefaultAnchors.read)),
        mood = MoodEntryEntity(today, mood, emptySet(), null, Instant.now(), if (sealed) Instant.now() else null),
        reasons = listOf("Deep work", "People"),
    )

    @Test fun tapTileMarksDoneAndRingCounts() {
        rule.setContent {
            OrbitTheme {
                var ui by remember { mutableStateOf(baseUi()) }
                EveningLog(ui, null, LogActions(onTap = { a ->
                    ui = ui.copy(anchors = ui.anchors.map { if (it.habit.id == a.habit.id) it.copy(day = AnchorStatus.toggle(it.day)) else it })
                }), onWeek = {})
            }
        }
        rule.onNodeWithContentDescription("0/2 anchors").assertIsDisplayed()
        rule.onNodeWithTag("anchor-Meditate").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("1/2 anchors").assertIsDisplayed()
        rule.onNodeWithText("Done", substring = true).assertIsDisplayed()
    }

    @Test fun pickingAMoodRevealsChips() {
        rule.setContent {
            OrbitTheme {
                var ui by remember { mutableStateOf(baseUi()) }
                EveningLog(ui, null, LogActions(onMood = { m -> ui = ui.copy(mood = ui.mood!!.copy(mood = m)) }), onWeek = {})
            }
        }
        rule.onAllNodesWithText("Deep work").assertCountEquals(0)
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Calm"))
        rule.onNodeWithText("Calm").performClick()
        rule.waitForIdle()
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Deep work"))
        rule.onNodeWithText("Deep work").assertIsDisplayed()
    }

    @Test fun sealedShowsTheStar() {
        rule.setContent {
            OrbitTheme {
                SealedScreen(baseUi(Mood.HAPPY, sealed = true), monthOnly = false, celebrate = false, quietUntil = "07:30",
                    xpToday = 25, level = 7, onGoodnight = {}, onBack = {})
            }
        }
        rule.onNodeWithTag("sealed-star").assertIsDisplayed()
        rule.onNodeWithText("Today counted.").assertIsDisplayed()
        rule.onNodeWithText("Happy · 0 of 2 anchors").assertIsDisplayed()
    }
}
