package com.gurnoor.orbit

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gurnoor.orbit.data.CourseEntity
import com.gurnoor.orbit.data.Subject
import com.gurnoor.orbit.domain.CalColour
import com.gurnoor.orbit.domain.ClassSlot
import com.gurnoor.orbit.ui.classes.DayToggles
import com.gurnoor.orbit.ui.classes.TimeGridSheet
import com.gurnoor.orbit.ui.classes.WeekHero
import com.gurnoor.orbit.ui.theme.OrbitTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalTime

/** CLASSES_SPEC K1/K2 parts (pure components; no calendar is touched). */
@RunWith(AndroidJUnit4::class)
class ClassesUiTest {
    @get:Rule val rule = createComposeRule()

    @Test fun daysToggleOnAndOff() {
        var days by mutableStateOf(setOf(1))
        rule.setContent { OrbitTheme { DayToggles(days, { days = it }) } }
        rule.onNodeWithContentDescription("Monday").assertIsOn().performClick()
        rule.onNodeWithContentDescription("Friday").assertIsOff().performClick()
        rule.runOnIdle { assertEquals(setOf(5), days) }
    }

    @Test fun anyTimeIsTwoTaps() {
        var saved = 0
        rule.setContent { OrbitTheme { TimeGridSheet("Starts", 540, {}, { saved = it }) } }
        rule.onNodeWithContentDescription("14 o'clock").performClick()
        rule.onNodeWithContentDescription("35 minutes past").performScrollTo().performClick()
        rule.onNodeWithText("14:35").assertExists()
        rule.onNodeWithText("Save").performClick()
        rule.runOnIdle { assertEquals(14 * 60 + 35, saved) }
    }

    /** A 06:30 class, a late one, a Sunday and three at once are all drawn. */
    @Test fun theWeekHoldsEveryClass() {
        fun slot(d: Int, h: Int, m: Int = 0, len: Int = 60) = ClassSlot(0, d, LocalTime.of(h, m), len)
        fun subject(n: String, vararg s: ClassSlot) = Subject(CourseEntity(semesterId = 1, code = "", name = n), s.toList(), CalColour.SAGE)
        rule.setContent {
            OrbitTheme {
                WeekHero(listOf(subject("Yoga", slot(7, 6, 30), slot(1, 23, 0, 90)), subject("Maths", slot(1, 10)), subject("Physics", slot(1, 10, 30)), subject("Ethics", slot(1, 10, 15))))
            }
        }
        rule.onNodeWithText("5 classes · 5 h 30 m").assertExists()
        listOf("Yoga, Sunday 06:30", "Yoga, Monday 23:00", "Maths, Monday 10:00", "Physics, Monday 10:30", "Ethics, Monday 10:15")
            .forEach { rule.onNodeWithContentDescription(it).assertExists() }
    }
}
