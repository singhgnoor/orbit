package com.gurnoor.orbit.domain

import com.gurnoor.orbit.domain.TaskSize.DEEP
import com.gurnoor.orbit.domain.TaskSize.MEDIUM
import com.gurnoor.orbit.domain.TaskSize.QUICK
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TaskSizerTest {
    private fun size(t: String) = TaskSizer.guess(t).size

    @Test fun phrases() {
        val cases = listOf(
            "Reply to Sam" to QUICK, "Message the club group" to QUICK, "Text mum about Sunday" to QUICK,
            "Call the dentist" to QUICK, "Check the bus timings" to QUICK, "Send the form" to QUICK,
            "Pay the electricity bill" to QUICK, "Order a desk lamp" to QUICK, "Book a haircut" to QUICK,
            "Remind Sam about the notes" to QUICK, "Ask about the lab slot" to QUICK, "Confirm the room booking" to QUICK,
            "Email the professor" to QUICK, "Replied to the thread" to QUICK,
            "Read paper on caching" to DEEP, "Study for MA101" to DEEP, "Revise chapter 3" to DEEP,
            "Write the intro" to DEEP, "Build the settings screen" to DEEP, "Implement login" to DEEP,
            "Design the poster" to DEEP, "Deep work on the project" to DEEP, "Focus block" to DEEP,
            "Draft project report" to DEEP, "Practice scales" to DEEP, "Prepare slides" to DEEP,
            "Fix login page" to MEDIUM, "Clean the room" to MEDIUM, "Read chapter 4" to MEDIUM,
            "Groceries" to MEDIUM, "" to MEDIUM,
        )
        for ((t, s) in cases) assertEquals("\"$t\"", s, size(t))
        assert(cases.size >= 25)
    }

    @Test fun explicitDurationsWinAndKeepTheMinutes() {
        assertEquals(TaskSizer.Guess(QUICK, 10, TaskSizer.Kind.MESSAGES), TaskSizer.guess("Reply to mails 10 min"))
        assertEquals(QUICK, size("Write a haiku 15 min"))
        assertEquals(15, TaskSizer.guess("write a haiku 15 min").minutes)
        assertEquals(MEDIUM, size("Call the bank 16 min"))
        assertEquals(MEDIUM, size("Study 45 minutes"))
        assertEquals(59, TaskSizer.guess("study 59m").minutes)
        assertEquals(DEEP, size("Email backlog 1h"))
        assertEquals(90, TaskSizer.guess("Deep work 1.5h").minutes)
        assertEquals(150, TaskSizer.guess("Report 2h 30m").minutes)
        assertEquals(60, TaskSizer.guess("Clean up an hour").minutes)
        assertEquals(DEEP, size("Clean up an hour"))
        assertEquals(30, TaskSizer.guess("Text back half an hour").minutes)
    }

    @Test fun bothKindsMatchFirstWordWins() {
        assertEquals(QUICK, size("Reply about the report"))
        assertEquals(DEEP, size("Write a reply to the review"))
        assertEquals(QUICK, size("Check the study plan"))
        assertEquals(DEEP, size("Study, then text Sam"))
    }

    @Test fun wordsAreWholeWords() {
        assertEquals(MEDIUM, size("Checkout the new store")) // "check" inside "checkout"
        assertEquals(MEDIUM, size("Payroll form"))
        assertEquals(MEDIUM, size("Context switching notes"))
        assertNull(TaskSizer.guess("Callum's birthday").minutes)
    }

    @Test fun kinds() {
        assertEquals(TaskSizer.Kind.READING, TaskSizer.kind("Read chapter 4"))
        assertEquals(TaskSizer.Kind.CODING, TaskSizer.kind("Fix login page"))
        assertEquals(TaskSizer.Kind.WRITING, TaskSizer.kind("Draft project report"))
        assertEquals(TaskSizer.Kind.MESSAGES, TaskSizer.kind("Reply to Sam"))
        assertEquals(TaskSizer.Kind.PRACTICE, TaskSizer.kind("Codeforces practice"))
        assertEquals(TaskSizer.Kind.OTHER, TaskSizer.kind("Groceries"))
    }

    @Test fun minutesFallBackToTheSize() {
        assertEquals(90, TaskSizer.minutes(DEEP, null, "x"))
        assertEquals(45, TaskSizer.minutes(DEEP, 45, "x"))
        assertEquals(5, TaskSizer.minutes(null, null, "Reply to Sam"))
    }
}
