package com.gurnoor.orbit.domain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.time.Duration
import java.time.Instant

/**
 * Upcoming Codeforces rounds (CALENDAR_SPEC 5.9). Suggested only, never added on their own.
 * The third and last allowed network endpoint.
 */
object ContestFeed {
    const val URL = "https://codeforces.com/api/contest.list?gym=false"

    val CACHE_AHEAD: Duration = Duration.ofDays(7)
    val SUGGEST_AHEAD: Duration = Duration.ofHours(48)
    private const val GYM_MIN_ID = 100_000L

    data class Contest(val id: Long, val name: String, val startAt: Instant, val durationSec: Int, val divisions: Set<Division>) {
        val ref: String get() = ref(id)
        val endAt: Instant get() = startAt.plusSeconds(durationSec.toLong())
    }

    data class Cached(val contest: Contest, val dismissedAt: Instant?)

    fun ref(id: Long) = "cf:$id"

    /** BEFORE-phase, non-gym contests starting within the next 7 days. Null on anything unexpected. */
    fun parse(json: String, now: Instant): List<Contest>? = runCatching {
        val root = Json.parseToJsonElement(json).jsonObject
        if (root["status"]?.jsonPrimitive?.contentOrNull != "OK") return null
        root["result"]!!.jsonArray.mapNotNull { el ->
            val o = el.jsonObject
            val id = o["id"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null
            if (id >= GYM_MIN_ID) return@mapNotNull null
            if (o["phase"]?.jsonPrimitive?.contentOrNull != "BEFORE") return@mapNotNull null
            val start = o["startTimeSeconds"]?.jsonPrimitive?.longOrNull?.let(Instant::ofEpochSecond) ?: return@mapNotNull null
            if (start < now || start > now.plus(CACHE_AHEAD)) return@mapNotNull null
            val name = o["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val dur = o["durationSeconds"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
            Contest(id, name, start, dur, divisions(name))
        }.sortedBy { it.startAt }
    }.getOrNull()

    /**
     * Divisions from the name. Combined rounds ("Div. 1 + Div. 2") match either.
     * Calm choice: a "Global Round" is open to everyone, so it counts as Div. 1 + Div. 2.
     */
    fun divisions(name: String): Set<Division> {
        val n = name.lowercase()
        val out = mutableSetOf<Division>()
        Regex("div\\.?\\s*([1-4])").findAll(n).forEach { m ->
            when (m.groupValues[1]) { "1" -> out += Division.DIV1; "2" -> out += Division.DIV2; "3" -> out += Division.DIV3; "4" -> out += Division.DIV4 }
        }
        if ("educational" in n) out += Division.EDU
        if ("global round" in n) { out += Division.DIV1; out += Division.DIV2 }
        return out
    }

    /** What Plan/Today may show as a dashed "+ Add" (CALENDAR_SPEC 5.9). */
    fun suggestions(
        cache: List<Cached>,
        now: Instant,
        enabled: Boolean,
        wanted: Set<Division>,
        addedRefs: Set<String>,
    ): List<Contest> {
        if (!enabled) return emptyList()
        return cache.asSequence()
            .filter { it.dismissedAt == null }
            .map { it.contest }
            .filter { it.startAt >= now && it.startAt <= now.plus(SUGGEST_AHEAD) }
            .filter { it.divisions.any { d -> d in wanted } }
            .filter { it.ref !in addedRefs }
            .sortedBy { it.startAt }
            .toList()
    }
}
