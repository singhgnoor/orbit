package com.gurnoor.orbit.domain

/**
 * Guesses a task's size from its words (ORBIT_3_SPEC §4.2). Pure Kotlin.
 * - An explicit duration wins (DumpParser's rules): ≤ 15 min Quick, 16–59 Medium, ≥ 60 Deep; minutes kept.
 * - Otherwise Quick words or Deep words; if both match, the one that comes first in the text wins.
 * - Otherwise Medium.
 * The guess is a preselected chip; once the user picks, it's never guessed over again.
 */
object TaskSizer {
    data class Guess(val size: TaskSize, val minutes: Int?, val kind: Kind)

    /** For DurationLearner (§5.6): which kind of work this is. */
    enum class Kind { READING, CODING, WRITING, PRACTICE, MESSAGES, OTHER }

    private val QUICK_WORDS = listOf("reply", "message", "text", "call", "check", "send", "pay", "order", "book", "remind", "ask", "confirm", "email")
    private val DEEP_WORDS = listOf("read paper", "study", "revise", "write", "build", "implement", "design", "deep work", "focus", "report", "practice", "prepare")

    /** Whole word plus simple endings: reply → replies, replied, replying. */
    private fun pattern(word: String): Regex {
        // Escape each word on its own: Regex.escape wraps in \Q…\E, so "\s+" must sit outside it.
        fun esc(w: String) = w.split(" ").joinToString("\\s+") { Regex.escape(it) }
        val forms = if (word.endsWith("y")) "(?:${esc(word)}(?:s|ing)?|${esc(word.dropLast(1))}(?:ies|ied))"
        else "${esc(word)}(?:s|es|ed|ing|d)?"
        return Regex("(?<![a-z])$forms(?![a-z])")
    }
    private val quickRx = QUICK_WORDS.map(::pattern)
    private val deepRx = DEEP_WORDS.map(::pattern)

    fun sizeForMinutes(m: Int): TaskSize = when {
        m <= 15 -> TaskSize.QUICK
        m < 60 -> TaskSize.MEDIUM
        else -> TaskSize.DEEP
    }

    fun guess(title: String): Guess {
        val t = title.lowercase()
        val kind = kind(t)
        DumpParser.durationMinutes(t)?.let { return Guess(sizeForMinutes(it), it, kind) }
        val q = quickRx.mapNotNull { it.find(t)?.range?.first }.minOrNull()
        val d = deepRx.mapNotNull { it.find(t)?.range?.first }.minOrNull()
        val size = when {
            q != null && d != null -> if (q <= d) TaskSize.QUICK else TaskSize.DEEP
            q != null -> TaskSize.QUICK
            d != null -> TaskSize.DEEP
            else -> TaskSize.MEDIUM
        }
        return Guess(size, null, kind)
    }

    private val KIND_WORDS = listOf(
        Kind.MESSAGES to listOf("reply", "message", "text", "email", "mail", "call", "send", "ask", "confirm", "remind"),
        Kind.READING to listOf("read", "paper", "chapter", "book", "article", "notes", "revise", "study"),
        Kind.CODING to listOf("code", "coding", "fix", "bug", "build", "implement", "deploy", "refactor", "app", "page", "api", "test", "debug"),
        Kind.WRITING to listOf("write", "draft", "report", "essay", "slides", "deck", "post", "blog", "design"),
        Kind.PRACTICE to listOf("practice", "problems", "exercise", "drill", "codeforces", "leetcode", "piano", "guitar", "gym", "run"),
    )

    /** The first kind word in the text decides; nothing → OTHER. */
    fun kind(title: String): Kind {
        val t = title.lowercase()
        return KIND_WORDS.flatMap { (k, ws) -> ws.mapNotNull { w -> pattern(w).find(t)?.range?.first?.let { it to k } } }
            .minByOrNull { it.first }?.second ?: Kind.OTHER
    }

    /** Minutes to plan for a task: explicit estimate, else the size's default. */
    fun minutes(size: TaskSize?, estimateMin: Int?, title: String): Int =
        estimateMin ?: (size ?: guess(title).size).defaultMinutes
}
