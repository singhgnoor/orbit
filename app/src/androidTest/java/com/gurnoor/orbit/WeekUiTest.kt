package com.gurnoor.orbit

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gurnoor.orbit.data.HabitEntity
import com.gurnoor.orbit.data.WeekDayState
import com.gurnoor.orbit.data.WeekState
import com.gurnoor.orbit.data.weekly
import com.gurnoor.orbit.domain.PartOfDay
import com.gurnoor.orbit.domain.WeekDay
import com.gurnoor.orbit.domain.WeekPlanner
import com.gurnoor.orbit.domain.Weeks
import com.gurnoor.orbit.ui.theme.OrbitTheme
import com.gurnoor.orbit.ui.week.WeekActions
import com.gurnoor.orbit.ui.week.WeekScreen
import com.gurnoor.orbit.ui.week.weekUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/** Your week on screen, with a made-up week. No data and no calendar is touched. */
@RunWith(AndroidJUnit4::class)
class WeekUiTest {
    @get:Rule val rule = createComposeRule()
    private val mon = LocalDate.of(2027, 1, 4)
    private val gym = HabitEntity(7, "Gym", timesPerWeek = 2, sessionMin = 60, windowStart = PartOfDay.EVENING.from, windowEnd = PartOfDay.EVENING.to)
    private val moved = ArrayList<LocalDate>()
    private var set = 0
    private var skipped = 0
    private var next = 0

    private fun show(habits: List<HabitEntity> = listOf(gym), evening: Boolean = false): String {
        val days = Weeks.days(mon)
        val week = WeekPlanner.Week(days.map { WeekDay(it) }, mon, 600, emptyList())
        val ui = weekUi(WeekState(mon, habits, habits.weekly(emptyList()), week, days.map { WeekDayState(it, emptyList(), emptyList(), false, null) }, emptyList(), null, true, 0), emptyList(), emptyList())
        rule.setContent {
            OrbitTheme {
                WeekScreen(ui, mon, WeekActions(onMoveTo = { _, d -> moved += d }, onSet = { set++ }, onSkip = { skipped++ }), if (evening) ({ next++ }) else null)
            }
        }
        return ui.items.values.flatten().firstOrNull()?.key.orEmpty()
    }

    @Test fun setTheWeekIsThereWhileSomethingIsDashed() {
        show()
        rule.onNodeWithTag("set-week").assertIsDisplayed().performClick()
        assertEquals(1, set)
    }

    @Test fun holdAndDragMovesASessionToTheDayUnderTheFinger() {
        val key = show()
        val from = LocalDate.parse(key.substringAfter(':'))
        rule.onNodeWithTag("session-$key").performTouchInput {
            down(center); advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            repeat(8) { moveBy(Offset(0f, 20f)); advanceEventTime(16) }
            up()
        }
        rule.runOnIdle { assertTrue("moved to $moved from $from", moved.size == 1 && moved.single().isAfter(from)) }
    }

    @Test fun talkBackCanMoveItWithoutDragging() {
        val key = show()
        val actions = rule.onNodeWithTag("session-$key").fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions).orEmpty()
        assertEquals(5, actions.size)
        rule.runOnIdle { actions.last().action() }
        assertEquals(1, moved.size)
    }

    @Test fun sundaysStepCanBeSkipped() {
        show(evening = true)
        rule.onNodeWithText("Not this week").performClick()
        assertEquals(1 to 1, skipped to next)
        assertEquals(0, set)
    }

    @Test fun anEmptyWeekOffersARhythm() {
        show(habits = emptyList())
        rule.onNodeWithText("Add a weekly rhythm").assertIsDisplayed()
        rule.onNodeWithTag("set-week").assertDoesNotExist()
    }
}
