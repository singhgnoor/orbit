package com.gurnoor.orbit.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DumpChipsTest {
    private fun both(t: String) = DumpChips.of(t).let { it.commitment to it.decision }

    @Test fun everyCommitmentWord() {
        listOf(
            "CityHack hackathon in March", "join the robotics club", "apply for the summer lab", "register for the workshop", "volunteer at the library",
            "lead the poster team", "organise the quiz night", "organize the quiz night", "signed up for tutoring", "sign up for tutoring",
            "the treasurer role", "chess club", "events coordinator", "intern at a studio",
        ).forEach { assertTrue(it, DumpChips.of(it).commitment) }
    }

    @Test fun everyDecisionWord() {
        listOf(
            "should I take the evening elective", "decide on a laptop", "deciding between two labs", "choose a topic", "choosing a topic",
            "buy the lamp or not", "whether to move desks",
        ).forEach { assertTrue(it, DumpChips.of(it).decision) }
    }

    @Test fun caseAndPunctuationDontMatter() {
        assertEquals(true to false, both("HACKATHON!!"))
        assertEquals(true to false, both("(signed-up: tutoring)"))
        assertEquals(false to true, both("Elective… or not?"))
        assertEquals(false to true, both("Should  I, really"))
    }

    @Test fun bothChipsWhenBothMatch() = assertEquals(true to true, both("Should I join the robotics club?"))

    @Test fun wholeWordsOnly() {
        listOf("Read chapter 4", "misleading headline", "clubs sandwich leaderboard", "internal notes", "parole", "for nothing", "", "joint account")
            .forEach { assertFalse(it, DumpChips.of(it).any) }
    }
}
