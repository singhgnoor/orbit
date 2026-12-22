package com.gurnoor.orbit.domain

/**
 * The quiet "→ Commitment" and "→ Decision" chips under a thought (ORBIT_3_1_SPEC §3.2, §4.2).
 * Whole words only: "lead" is a hint, "misleading" isn't.
 */
object DumpChips {
    private val COMMITMENT = listOf(
        "hackathon", "join", "apply", "register", "volunteer", "lead", "organise", "organize",
        "signed up", "sign up", "role", "club", "coordinator", "intern",
    )
    private val DECISION = listOf("should i", "decide", "deciding", "choose", "choosing", "or not", "whether")

    data class Hints(val commitment: Boolean, val decision: Boolean) {
        val any: Boolean get() = commitment || decision
    }

    fun of(text: String): Hints {
        val words = " " + text.lowercase().replace(NOT_WORD, " ").trim() + " "
        return Hints(COMMITMENT.any { " $it " in words }, DECISION.any { " $it " in words })
    }

    private val NOT_WORD = Regex("[^\\p{L}\\p{N}]+")
}
