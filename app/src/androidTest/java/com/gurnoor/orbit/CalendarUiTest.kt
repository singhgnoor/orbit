package com.gurnoor.orbit

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gurnoor.orbit.data.OfferEdit
import com.gurnoor.orbit.domain.BusyItem
import com.gurnoor.orbit.domain.CalColour
import com.gurnoor.orbit.domain.ColorKind
import com.gurnoor.orbit.domain.EventKind
import com.gurnoor.orbit.domain.Interval
import com.gurnoor.orbit.domain.OverlapAdvisor
import com.gurnoor.orbit.ui.calendar.DayTimeline
import com.gurnoor.orbit.ui.calendar.DumpOfferSheet
import com.gurnoor.orbit.ui.calendar.OfferActions
import com.gurnoor.orbit.ui.calendar.OfferUi
import com.gurnoor.orbit.ui.calendar.TimelineItem
import com.gurnoor.orbit.ui.calendar.TimelineStyle
import com.gurnoor.orbit.ui.theme.OrbitTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.ZoneId

/** CALENDAR_SPEC §9 Compose UI tests (pure components; no calendar is touched). */
@RunWith(AndroidJUnit4::class)
class CalendarUiTest {
    @get:Rule val rule = createComposeRule()

    private val zone = ZoneId.of("Asia/Kolkata")
    private val day = LocalDate.of(2026, 11, 10)
    private fun t(h: Int, m: Int = 0) = day.atTime(h, m).atZone(zone)

    @Test fun acceptingASuggestionTurnsDashedIntoSolidWithItsTime() {
        rule.setContent {
            var accepted by remember { mutableStateOf(false) }
            OrbitTheme {
                DayTimeline(
                    dayStart = t(4), startHour = 8, endHour = 23, hourHeight = OrbitTheme.sizes.timelineHourPlan,
                    items = listOf(
                        TimelineItem(
                            key = "task:5", title = "2 · SA portal bug", meta = null, start = t(17), end = t(18),
                            style = if (accepted) TimelineStyle.ORBIT else TimelineStyle.SUGGESTION,
                            colour = Color(0xFF33B679), onAdd = if (accepted) null else ({ accepted = true }),
                        ),
                    ),
                    gaps = emptyList(), now = null, arriveKey = "ui-test",
                )
            }
        }
        rule.onNodeWithText("+ Add").assertIsDisplayed()
        rule.onNodeWithText("2 · SA portal bug").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("17:00").assertIsDisplayed()
        rule.onAllNodesWithText("+ Add").assertCountEquals(0)
    }

    @Test fun useFreeTimeMovesTheStartAndTheButtonLabel() {
        val busy = BusyItem("2 · IMC dealer bot — tune hedge()", Interval(t(14), t(16)))
        rule.setContent {
            var offer by remember {
                mutableStateOf(
                    OfferUi(
                        itemId = 1, text = "deep work 90 min today at 2",
                        edit = OfferEdit("Deep work", EventKind.BLOCK, day, 14 * 60, 90, false, ColorKind.FOCUS, CalColour.SAGE),
                        editing = true,
                        note = OverlapAdvisor.Note.Clash(busy, Interval(t(16), t(17, 30))),
                        today = day,
                    ),
                )
            }
            OrbitTheme {
                DumpOfferSheet(
                    offer,
                    OfferActions(onChange = { e -> offer = offer.copy(edit = e, note = null) }),
                )
            }
        }
        rule.onNodeWithText("Your IMC dealer bot block is 14:00–16:00.").assertIsDisplayed()
        rule.onNodeWithText("Add to calendar · 14:00–15:30").assertIsDisplayed()
        rule.onNodeWithText("Use 16:00").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Add to calendar · 16:00–17:30").assertIsDisplayed()
    }

    @Test fun twentyEventsStayReadable() {
        val items = (0 until 22).map { i ->
            val start = t(8).plusMinutes(i * 35L)
            TimelineItem("e$i", "Event $i", null, start, start.plusMinutes(if (i % 3 == 0) 10 else 50), TimelineStyle.BUSY, Color(0xFF7986CB))
        }
        rule.setContent {
            OrbitTheme {
                Column {
                    DayTimeline(t(4), 8, 23, OrbitTheme.sizes.timelineHourToday, items, emptyList(), null, "ui-test-22")
                }
            }
        }
        // Everything is either drawn or folded into a "+n" chip — nothing silently disappears.
        val shown = (0 until 22).count { i -> rule.onAllNodesWithText("Event $i").fetchSemanticsNodes().isNotEmpty() }
        val folded = rule.onAllNodesWithText("+", substring = true).fetchSemanticsNodes()
            .sumOf { node -> node.config.toString().let { Regex("\\+(\\d+)").find(it)?.groupValues?.get(1)?.toInt() ?: 0 } }
        assert(shown + folded == 22) { "shown=$shown folded=$folded" }
    }
}
