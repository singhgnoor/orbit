package com.gurnoor.orbit.domain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import java.time.LocalDate
import java.time.ZoneId

/**
 * DAILY_LOG_SPEC §5.4: distinct accepted (contestId, problem.index) inside the DayClock day.
 * Returns null on anything unexpected — callers fail silently.
 */
object CodeforcesCounter {
    fun url(handle: String) = "https://codeforces.com/api/user.status?handle=$handle&from=1&count=100"

    fun count(json: String, day: LocalDate, dayClock: DayClock, zone: ZoneId): Int? = runCatching {
        val root = Json.parseToJsonElement(json).jsonObject
        if (root["status"]?.jsonPrimitive?.contentOrNull != "OK") return null
        val from = dayClock.startOf(day).atZone(zone).toEpochSecond()
        val to = dayClock.endOf(day).atZone(zone).toEpochSecond()
        root["result"]!!.jsonArray.map { it.jsonObject }
            .filter { it["verdict"]?.jsonPrimitive?.contentOrNull == "OK" }
            .filter { it["creationTimeSeconds"]!!.jsonPrimitive.long.let { t -> t in from until to } }
            .mapNotNull { s ->
                val p = s["problem"] as? JsonObject ?: return@mapNotNull null
                val contest = p["contestId"]?.jsonPrimitive?.intOrNull ?: s["contestId"]?.jsonPrimitive?.int
                (contest to p["index"]?.jsonPrimitive?.contentOrNull)
            }
            .toSet().size
    }.getOrNull()
}
