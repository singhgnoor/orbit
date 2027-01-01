package com.gurnoor.orbit

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gurnoor.orbit.domain.DayOffKind
import com.gurnoor.orbit.domain.DayRange
import com.gurnoor.orbit.ui.classes.DayOffEffect
import com.gurnoor.orbit.ui.classes.DayOffForm
import com.gurnoor.orbit.ui.classes.DayOffSheet
import com.gurnoor.orbit.ui.courses.CourseForm
import com.gurnoor.orbit.ui.courses.courseSentence
import com.gurnoor.orbit.ui.theme.OrbitTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/** The days-off sheet and the course sentence (pure components; no calendar is touched). */
@RunWith(AndroidJUnit4::class)
class DaysOffUiTest {
    @get:Rule val rule = createComposeRule()
    private val today = LocalDate.of(2027, 2, 10)

    private fun sheet(first: DayOffForm): () -> DayOffForm {
        var form by mutableStateOf(first)
        rule.setContent { OrbitTheme { DayOffSheet(form, today, DayOffEffect(9, 2, 1), { form = it }, {}, {}, {}) } }
        return { form }
    }

    @Test fun twoTapsMakeMidsems() {
        val form = sheet(DayOffForm(kind = DayOffKind.MIDSEM))
        rule.onNodeWithText("Clear these days").assertIsNotEnabled()
        rule.onNodeWithText("9").assertIsNotEnabled() // yesterday
        rule.onNodeWithContentDescription("Next month").performClick()
        rule.onNodeWithText("1").performClick()
        rule.onNodeWithText("6").performClick()
        rule.onNodeWithText("Mon 1 Mar to Sat 6 Mar. 9 classes make way. 1 study session moves later.").assertExists()
        rule.onNodeWithText("Clear these days").assertIsEnabled()
        rule.runOnIdle { assertEquals(DayRange(LocalDate.of(2027, 3, 1), LocalDate.of(2027, 3, 6)), form().range); assertEquals(true, form().onCalendar) }
    }

    @Test fun tomorrowIsOneTapAndBlocksAreAskedFor() {
        val form = sheet(DayOffForm(kind = DayOffKind.HOLIDAY))
        rule.onNodeWithText("Tomorrow").performClick()
        rule.onNodeWithContentDescription("Clear 2 blocks planned in Orbit too").performScrollTo().performClick()
        rule.runOnIdle { assertEquals(DayRange(today.plusDays(1), today.plusDays(1)), form().range); assertEquals(true, form().clearBlocks) }
    }

    @Test fun theCourseSaysWhenItEnds() {
        var f by mutableStateOf(CourseForm(firstDay = today))
        rule.setContent { OrbitTheme { androidx.compose.material3.Text(courseSentence(f, if (f.days.isEmpty()) emptyList() else listOf(today, today.plusDays(8)))) } }
        rule.onNodeWithText("Give it a name to start.").assertExists()
        rule.runOnIdle { f = f.copy(name = "Machine Learning", days = setOf(3, 4)) }
        rule.onNodeWithText("2 sessions of 1 h, every Wed and Thu from Wed 10 Feb. You'd finish around Thu 18 Feb.").assertExists()
    }
}
