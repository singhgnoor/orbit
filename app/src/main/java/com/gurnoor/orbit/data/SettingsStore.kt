package com.gurnoor.orbit.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.gurnoor.orbit.domain.ColorKind
import com.gurnoor.orbit.domain.DayClock
import com.gurnoor.orbit.domain.Division
import com.gurnoor.orbit.domain.Energy
import com.gurnoor.orbit.domain.LogModes
import com.gurnoor.orbit.domain.SleepScore
import com.gurnoor.orbit.domain.NudgePolicy
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "orbit_settings")

/** Everything the user can change, plus a little bookkeeping (nudge state, intro timing). */
data class Settings(
    val name: String = "",
    val eveningMinutes: Int = 20 * 60,
    val followUpEnabled: Boolean = true,
    val followUpMinutes: Int = 21 * 60 + 30,
    val morningMinutes: Int = 7 * 60 + 30,
    val quietStartMinutes: Int = 22 * 60,
    val quietEndMinutes: Int = 7 * 60 + 30,
    val dayStartMinutes: Int = DayClock.DEFAULT_DAY_START,
    val lastEnergy: Energy = Energy.STEADY,
    /** Empty = every visible calendar counts. */
    val calendarIds: Set<String> = emptySet(),
    val notionToken: String = "",
    val notionDatabaseId: String = "",
    /** One quiet hint shown in Settings when the Notion pull fails. */
    val notionHint: String = "",
    val onboardingDone: Boolean = false,
    val introPlayedAt: Long = 0L,
    /** Debug only: "Simulate next day" shifts the app clock by whole days. */
    val debugDayOffset: Int = 0,
    val freshStartDismissed: LocalDate? = null,
    // Daily log (DAILY_LOG_SPEC §4).
    /** Blank = the Codeforces anchor works as a manual tile. */
    val codeforcesHandle: String = "",
    val sleepTargetMinutes: Int = SleepScore.DEFAULT_TARGET_MIN,
    val targetMidpointMinutes: Int = SleepScore.DEFAULT_TARGET_MIDPOINT,
    val logMorningUntil: Int = LogModes.MORNING_UNTIL,
    val logEveningFrom: Int = LogModes.EVENING_FROM,
    val usageAccessExplained: Boolean = false,
    val healthExplained: Boolean = false,
    val calendarExplained: Boolean = false,
    /** The user-editable "What shaped it?" chips, in order. */
    val moodReasons: List<String> = DEFAULT_REASONS,
    /** The day the score count-up last played (M7 runs on the first open each day only). */
    val scoreRevealedFor: LocalDate? = null,
    // Calendar addendum (CALENDAR_SPEC §4).
    /** The only calendar Orbit ever writes to. Null = none picked; write offers stay hidden. */
    val orbitCalendarId: Long? = null,
    /** Null = not chosen yet: every synced calendar except holidays/birthdays (or the legacy [calendarIds]). */
    val visibleCalendarIds: Set<Long>? = null,
    /** ColorKind → Google colour key; missing kinds use ColourPicker.DEFAULTS. */
    val colourMap: Map<ColorKind, String> = emptyMap(),
    val suggestContests: Boolean = true,
    val contestDivisions: Set<Division> = DEFAULT_DIVISIONS,
    val defaultBlockMinutes: Int = 60,
    val fallbackReminderMinutes: Int = 10,
    /** Minutes before each class for the calendar's own reminder; null = none (CLASSES_SPEC §3). */
    val classReminderMinutes: Int? = null,
    /** The one-screen calendar explainer (read + write) was answered. */
    val calendarFeatureExplained: Boolean = false,
    /** "We picked your Orbit calendar" was shown once in Settings. */
    val orbitCalendarNoticeShown: Boolean = false,
    /** Debug only: Plan/Today/dump read and write a fake in-memory calendar. */
    val useFakeCalendar: Boolean = false,
    /** Debug only: pretend the time of day is this (minutes), for seeded screenshots (CALENDAR_SPEC §8). */
    val debugTimeOfDay: Int? = null,
    /** Ledger ids of a confirmed bulk removal still being worked through (see CalendarService.removeGradually). */
    val pendingRemovals: Set<Long> = emptySet(),
    // Quick capture addendum (QUICK_CAPTURE_SPEC §4).
    /** BCP-47 tag, or "" for the device default. */
    val speechLanguage: String = "en-IN",
    /** QC0: Google's default service is more accurate, so on-device is the offline fallback unless this is on. */
    val preferOnDeviceSpeech: Boolean = false,
    /** A RecognitionService component (flattened); null = the system default. */
    val speechServiceComponent: String? = null,
    val quickCaptureExplained: Boolean = false,
    val tileAddPromptShown: Boolean = false,
    /** Debug only: SAMPLE / NOTHING / NETWORK replaces real speech with a scripted fake. */
    val debugFakeSpeech: String? = null,
    // Orbit 3 · Phone (ORBIT_3_SPEC §8).
    /** The 15-minute check-in (§8.5). Which apps is per app in wellbeing.db. */
    val checkInsOn: Boolean = true,
    /** §5.5 breathing room between suggested blocks. */
    val breathingRoom: Boolean = true,
    /** S4 was opened once (Shape offers it until then). */
    val everydaySeen: Boolean = false,
    /** Minutes of one stretch before the check-in (10–60). */
    val checkInMinutes: Int = 15,
    /** The first-opening label review (§8.4) was done or skipped. */
    val phoneLabelsReviewed: Boolean = false,
    /** The calm screen about exact alarms and battery was shown (§8.5). */
    val checkInTimingExplained: Boolean = false,
    /** Orbit dev only (timing spike): check-in limit in seconds. Ignored outside the dev build. */
    val debugCheckInSeconds: Int? = null,
    /** Epoch day Orbit 3.0 first ran (for §7.2 "Is Orbit helping?"). */
    val v3Since: Long? = null,
    // Orbit 3.1 (docs/notes/r-commitments-and-decisions.md): one of each per evening.
    /** The last evening a "sleep on it" row was answered or put off. */
    val sleepOnItHandled: LocalDate? = null,
    /** The last evening a decision review was answered or put off ("Not tonight"). */
    val decisionReviewHandled: LocalDate? = null,
) {
    companion object {
        val DEFAULT_REASONS = listOf("Deep work", "People", "Good sleep", "Workout", "Exams", "Tired", "Health", "Weather")
        val DEFAULT_DIVISIONS = setOf(Division.DIV2, Division.DIV3, Division.EDU)
    }

    val nudgeConfig: NudgePolicy.Config
        get() = NudgePolicy.Config(
            eveningMinutes = eveningMinutes,
            followUpEnabled = followUpEnabled,
            followUpMinutes = followUpMinutes,
            morningMinutes = morningMinutes,
            quietStartMinutes = quietStartMinutes,
            quietEndMinutes = quietEndMinutes,
            dayStartMinutes = dayStartMinutes,
        )
    val dayClock: DayClock get() = DayClock(dayStartMinutes)
}

/** Per-evening bookkeeping for [NudgePolicy], keyed by the plan date it belongs to. */
data class NudgeLog(
    val planDate: LocalDate? = null,
    val eveningCount: Int = 0,
    val eveningPosted: Boolean = false,
    val eveningDismissed: Boolean = false,
    val morningSentFor: LocalDate? = null,
)

class SettingsStore(private val context: Context) {
    companion object {
        /** Never written into a backup, and kept as they are on restore. */
        val NOT_BACKED_UP = setOf("notion_token")
    }

    private object K {
        val name = stringPreferencesKey("name")
        val evening = intPreferencesKey("evening_minutes")
        val followUpOn = booleanPreferencesKey("follow_up_enabled")
        val followUp = intPreferencesKey("follow_up_minutes")
        val morning = intPreferencesKey("morning_minutes")
        val quietStart = intPreferencesKey("quiet_start")
        val quietEnd = intPreferencesKey("quiet_end")
        val dayStart = intPreferencesKey("day_start")
        val energy = stringPreferencesKey("last_energy")
        val calendars = stringSetPreferencesKey("calendar_ids")
        val notionToken = stringPreferencesKey("notion_token")
        val notionDb = stringPreferencesKey("notion_db")
        val notionHint = stringPreferencesKey("notion_hint")
        val onboarding = booleanPreferencesKey("onboarding_done")
        val introAt = longPreferencesKey("intro_played_at")
        val dayOffset = intPreferencesKey("debug_day_offset")
        val freshDismissed = longPreferencesKey("fresh_start_dismissed")
        val nPlanDate = longPreferencesKey("nudge_plan_date")
        val nCount = intPreferencesKey("nudge_evening_count")
        val nPosted = booleanPreferencesKey("nudge_evening_posted")
        val nDismissed = booleanPreferencesKey("nudge_evening_dismissed")
        val nMorning = longPreferencesKey("nudge_morning_sent")
        val cfHandle = stringPreferencesKey("codeforces_handle")
        val sleepTarget = intPreferencesKey("sleep_target_minutes")
        val midpoint = intPreferencesKey("target_midpoint")
        val morningUntil = intPreferencesKey("log_morning_until")
        val eveningFrom = intPreferencesKey("log_evening_from")
        val usageExplained = booleanPreferencesKey("usage_access_explained")
        val healthExplained = booleanPreferencesKey("health_explained")
        val calendarExplained = booleanPreferencesKey("calendar_explained")
        val reasons = stringPreferencesKey("mood_reasons")
        val scoreRevealed = longPreferencesKey("score_revealed_for")
        val orbitCalendar = longPreferencesKey("orbit_calendar_id")
        val visibleCalendars = stringSetPreferencesKey("visible_calendar_ids")
        val colourMap = stringPreferencesKey("colour_map")
        val suggestContests = booleanPreferencesKey("suggest_contests")
        val speechLanguage = stringPreferencesKey("speech_language")
        val preferOnDevice = booleanPreferencesKey("prefer_on_device_speech")
        val speechService = stringPreferencesKey("speech_service_component")
        val qcExplained = booleanPreferencesKey("quick_capture_explained")
        val tilePrompt = booleanPreferencesKey("tile_add_prompt_shown")
        val fakeSpeech = stringPreferencesKey("debug_fake_speech")
        val divisions = stringSetPreferencesKey("contest_divisions")
        val blockMinutes = intPreferencesKey("default_block_minutes")
        val reminderMinutes = intPreferencesKey("fallback_reminder_minutes")
        val calFeatureExplained = booleanPreferencesKey("calendar_feature_explained")
        val orbitCalNotice = booleanPreferencesKey("orbit_calendar_notice_shown")
        val fakeCalendar = booleanPreferencesKey("use_fake_calendar")
        val debugTime = intPreferencesKey("debug_time_of_day")
        val classReminder = intPreferencesKey("class_reminder_minutes")
        val pendingRemovals = stringSetPreferencesKey("pending_removals")
        val checkInsOn = booleanPreferencesKey("check_ins_on")
        val breathingRoom = booleanPreferencesKey("breathing_room")
        val everydaySeen = booleanPreferencesKey("everyday_seen")
        val checkInMinutes = intPreferencesKey("check_in_minutes")
        val labelsReviewed = booleanPreferencesKey("phone_labels_reviewed")
        val timingExplained = booleanPreferencesKey("check_in_timing_explained")
        val debugCheckInSeconds = intPreferencesKey("debug_check_in_seconds")
        val v3Since = longPreferencesKey("v3_since")
        val sleepOnIt = longPreferencesKey("sleep_on_it_handled")
        val decisionReview = longPreferencesKey("decision_review_handled")
    }

    val settings: Flow<Settings> = context.dataStore.data.map { p ->
        Settings(
            name = p[K.name] ?: "",
            eveningMinutes = p[K.evening] ?: 20 * 60,
            followUpEnabled = p[K.followUpOn] ?: true,
            followUpMinutes = p[K.followUp] ?: (21 * 60 + 30),
            morningMinutes = p[K.morning] ?: (7 * 60 + 30),
            quietStartMinutes = p[K.quietStart] ?: (22 * 60),
            quietEndMinutes = p[K.quietEnd] ?: (7 * 60 + 30),
            dayStartMinutes = p[K.dayStart] ?: DayClock.DEFAULT_DAY_START,
            lastEnergy = p[K.energy]?.let { runCatching { Energy.valueOf(it) }.getOrNull() } ?: Energy.STEADY,
            calendarIds = p[K.calendars] ?: emptySet(),
            notionToken = p[K.notionToken] ?: "",
            notionDatabaseId = p[K.notionDb] ?: "",
            notionHint = p[K.notionHint] ?: "",
            onboardingDone = p[K.onboarding] ?: false,
            introPlayedAt = p[K.introAt] ?: 0L,
            debugDayOffset = p[K.dayOffset] ?: 0,
            freshStartDismissed = p[K.freshDismissed]?.let(LocalDate::ofEpochDay),
            codeforcesHandle = p[K.cfHandle] ?: "",
            sleepTargetMinutes = p[K.sleepTarget] ?: SleepScore.DEFAULT_TARGET_MIN,
            targetMidpointMinutes = p[K.midpoint] ?: SleepScore.DEFAULT_TARGET_MIDPOINT,
            logMorningUntil = p[K.morningUntil] ?: LogModes.MORNING_UNTIL,
            logEveningFrom = p[K.eveningFrom] ?: LogModes.EVENING_FROM,
            usageAccessExplained = p[K.usageExplained] ?: false,
            healthExplained = p[K.healthExplained] ?: false,
            calendarExplained = p[K.calendarExplained] ?: false,
            moodReasons = p[K.reasons]?.split("|")?.filter { it.isNotBlank() } ?: Settings.DEFAULT_REASONS,
            scoreRevealedFor = p[K.scoreRevealed]?.let(LocalDate::ofEpochDay),
            orbitCalendarId = p[K.orbitCalendar],
            visibleCalendarIds = p[K.visibleCalendars]?.mapNotNull { it.toLongOrNull() }?.toSet(),
            colourMap = decodeColourMap(p[K.colourMap]),
            suggestContests = p[K.suggestContests] ?: true,
            contestDivisions = p[K.divisions]?.mapNotNull { runCatching { Division.valueOf(it) }.getOrNull() }?.toSet() ?: Settings.DEFAULT_DIVISIONS,
            defaultBlockMinutes = p[K.blockMinutes] ?: 60,
            fallbackReminderMinutes = p[K.reminderMinutes] ?: 10,
            classReminderMinutes = p[K.classReminder],
            calendarFeatureExplained = p[K.calFeatureExplained] ?: false,
            orbitCalendarNoticeShown = p[K.orbitCalNotice] ?: false,
            useFakeCalendar = p[K.fakeCalendar] ?: false,
            debugTimeOfDay = p[K.debugTime],
            pendingRemovals = p[K.pendingRemovals]?.mapNotNull { it.toLongOrNull() }?.toSet() ?: emptySet(),
            speechLanguage = p[K.speechLanguage] ?: "en-IN",
            preferOnDeviceSpeech = p[K.preferOnDevice] ?: false,
            speechServiceComponent = p[K.speechService],
            quickCaptureExplained = p[K.qcExplained] ?: false,
            tileAddPromptShown = p[K.tilePrompt] ?: false,
            debugFakeSpeech = p[K.fakeSpeech],
            checkInsOn = p[K.checkInsOn] ?: true,
            breathingRoom = p[K.breathingRoom] ?: true,
            everydaySeen = p[K.everydaySeen] ?: false,
            checkInMinutes = p[K.checkInMinutes] ?: 15,
            phoneLabelsReviewed = p[K.labelsReviewed] ?: false,
            checkInTimingExplained = p[K.timingExplained] ?: false,
            debugCheckInSeconds = p[K.debugCheckInSeconds],
            v3Since = p[K.v3Since],
            sleepOnItHandled = p[K.sleepOnIt]?.let(LocalDate::ofEpochDay),
            decisionReviewHandled = p[K.decisionReview]?.let(LocalDate::ofEpochDay),
        )
    }

    private fun decodeColourMap(v: String?): Map<ColorKind, String> = v?.split(",")?.mapNotNull { pair ->
        val (k, c) = pair.split("=").takeIf { it.size == 2 } ?: return@mapNotNull null
        runCatching { ColorKind.valueOf(k) }.getOrNull()?.let { it to c }
    }?.toMap() ?: emptyMap()

    val nudgeLog: Flow<NudgeLog> = context.dataStore.data.map { p ->
        NudgeLog(
            planDate = p[K.nPlanDate]?.let(LocalDate::ofEpochDay),
            eveningCount = p[K.nCount] ?: 0,
            eveningPosted = p[K.nPosted] ?: false,
            eveningDismissed = p[K.nDismissed] ?: false,
            morningSentFor = p[K.nMorning]?.let(LocalDate::ofEpochDay),
        )
    }

    suspend fun current(): Settings = settings.first()

    /** The log for [planDate]; a log from an older evening reads as empty. */
    suspend fun nudgeLogFor(planDate: LocalDate): NudgeLog {
        val log = nudgeLog.first()
        return if (log.planDate == planDate) log else NudgeLog(planDate = planDate, morningSentFor = log.morningSentFor)
    }

    suspend fun recordEveningPosted(planDate: LocalDate, first: Boolean) = context.dataStore.edit { p ->
        if (p[K.nPlanDate] != planDate.toEpochDay()) {
            p[K.nPlanDate] = planDate.toEpochDay(); p[K.nCount] = 0; p[K.nPosted] = false; p[K.nDismissed] = false
        }
        p[K.nCount] = (p[K.nCount] ?: 0) + 1
        if (first) p[K.nPosted] = true
    }

    suspend fun recordEveningDismissed(planDate: LocalDate) = context.dataStore.edit { p ->
        if (p[K.nPlanDate] == planDate.toEpochDay()) p[K.nDismissed] = true
    }

    suspend fun recordMorningSent(date: LocalDate) = context.dataStore.edit { it[K.nMorning] = date.toEpochDay() }

    private val updates = kotlinx.coroutines.sync.Mutex()

    /** One at a time: this writes every key, so two at once would undo each other (the removal queue lost events that way). */
    suspend fun update(transform: (Settings) -> Settings) = updates.withLock {
        val old = current()
        val s = transform(old)
        context.dataStore.edit { p ->
            p[K.name] = s.name
            p[K.evening] = s.eveningMinutes
            p[K.followUpOn] = s.followUpEnabled
            p[K.followUp] = s.followUpMinutes
            p[K.morning] = s.morningMinutes
            p[K.quietStart] = s.quietStartMinutes
            p[K.quietEnd] = s.quietEndMinutes
            p[K.dayStart] = s.dayStartMinutes
            p[K.energy] = s.lastEnergy.name
            p[K.calendars] = s.calendarIds
            p[K.notionToken] = s.notionToken
            p[K.notionDb] = s.notionDatabaseId
            p[K.notionHint] = s.notionHint
            p[K.onboarding] = s.onboardingDone
            p[K.introAt] = s.introPlayedAt
            p[K.dayOffset] = s.debugDayOffset
            val fd = s.freshStartDismissed
            if (fd == null) p.remove(K.freshDismissed) else p[K.freshDismissed] = fd.toEpochDay()
            p[K.cfHandle] = s.codeforcesHandle.trim()
            p[K.sleepTarget] = s.sleepTargetMinutes
            p[K.midpoint] = s.targetMidpointMinutes
            p[K.morningUntil] = s.logMorningUntil
            p[K.eveningFrom] = s.logEveningFrom
            p[K.usageExplained] = s.usageAccessExplained
            p[K.healthExplained] = s.healthExplained
            p[K.calendarExplained] = s.calendarExplained
            p[K.reasons] = s.moodReasons.joinToString("|") { it.replace("|", "").replace(",", "").trim() }
            val sr = s.scoreRevealedFor
            if (sr == null) p.remove(K.scoreRevealed) else p[K.scoreRevealed] = sr.toEpochDay()
            val oc = s.orbitCalendarId
            if (oc == null) p.remove(K.orbitCalendar) else p[K.orbitCalendar] = oc
            val vis = s.visibleCalendarIds
            if (vis == null) p.remove(K.visibleCalendars) else p[K.visibleCalendars] = vis.map { it.toString() }.toSet()
            p[K.colourMap] = s.colourMap.entries.joinToString(",") { "${it.key.name}=${it.value}" }
            p[K.suggestContests] = s.suggestContests
            p[K.divisions] = s.contestDivisions.map { it.name }.toSet()
            p[K.blockMinutes] = s.defaultBlockMinutes
            p[K.reminderMinutes] = s.fallbackReminderMinutes
            val cr = s.classReminderMinutes
            if (cr == null) p.remove(K.classReminder) else p[K.classReminder] = cr
            p[K.calFeatureExplained] = s.calendarFeatureExplained
            p[K.orbitCalNotice] = s.orbitCalendarNoticeShown
            p[K.fakeCalendar] = s.useFakeCalendar
            val dt = s.debugTimeOfDay
            if (dt == null) p.remove(K.debugTime) else p[K.debugTime] = dt
            p[K.pendingRemovals] = s.pendingRemovals.map { it.toString() }.toSet()
            p[K.speechLanguage] = s.speechLanguage
            p[K.preferOnDevice] = s.preferOnDeviceSpeech
            val sc = s.speechServiceComponent
            if (sc == null) p.remove(K.speechService) else p[K.speechService] = sc
            p[K.qcExplained] = s.quickCaptureExplained
            p[K.tilePrompt] = s.tileAddPromptShown
            val fs = s.debugFakeSpeech
            if (fs == null) p.remove(K.fakeSpeech) else p[K.fakeSpeech] = fs
            p[K.checkInsOn] = s.checkInsOn
            p[K.breathingRoom] = s.breathingRoom
            p[K.everydaySeen] = s.everydaySeen
            p[K.checkInMinutes] = s.checkInMinutes.coerceIn(10, 60)
            p[K.labelsReviewed] = s.phoneLabelsReviewed
            p[K.timingExplained] = s.checkInTimingExplained
            val dcs = s.debugCheckInSeconds
            if (dcs == null) p.remove(K.debugCheckInSeconds) else p[K.debugCheckInSeconds] = dcs
            s.v3Since?.let { p[K.v3Since] = it }
            s.sleepOnItHandled?.let { p[K.sleepOnIt] = it.toEpochDay() }
            s.decisionReviewHandled?.let { p[K.decisionReview] = it.toEpochDay() }
        }
        Unit
    }

    /**
     * Every preference as JSON for the local backup (ORBIT_3_SPEC §3.3), without the Notion token.
     * Shape: {"key": {"t": "s|i|l|b|f|d|ss", "v": value}}.
     */
    suspend fun exportForBackup(): String {
        val prefs = context.dataStore.data.first().asMap()
        val obj = kotlinx.serialization.json.buildJsonObject {
            for ((k, v) in prefs) {
                if (k.name in NOT_BACKED_UP) continue
                val (t, jv) = when (v) {
                    is String -> "s" to kotlinx.serialization.json.JsonPrimitive(v)
                    is Int -> "i" to kotlinx.serialization.json.JsonPrimitive(v)
                    is Long -> "l" to kotlinx.serialization.json.JsonPrimitive(v)
                    is Boolean -> "b" to kotlinx.serialization.json.JsonPrimitive(v)
                    is Float -> "f" to kotlinx.serialization.json.JsonPrimitive(v)
                    is Double -> "d" to kotlinx.serialization.json.JsonPrimitive(v)
                    is Set<*> -> "ss" to kotlinx.serialization.json.JsonArray(v.map { kotlinx.serialization.json.JsonPrimitive(it.toString()) })
                    else -> continue
                }
                put(k.name, kotlinx.serialization.json.buildJsonObject { put("t", kotlinx.serialization.json.JsonPrimitive(t)); put("v", jv) })
            }
        }
        return obj.toString()
    }

    /** Replaces every preference with the backup's, keeping this phone's Notion token. */
    suspend fun importFromBackup(json: String) {
        val obj = kotlinx.serialization.json.Json.parseToJsonElement(json) as kotlinx.serialization.json.JsonObject
        context.dataStore.edit { p ->
            val keep = p.asMap().filterKeys { it.name in NOT_BACKED_UP }
            p.clear()
            @Suppress("UNCHECKED_CAST")
            for ((k, v) in keep) p[k as Preferences.Key<Any>] = v
            for ((name, el) in obj) {
                if (name in NOT_BACKED_UP) continue
                val e = el as? kotlinx.serialization.json.JsonObject ?: continue
                val t = (e["t"] as? kotlinx.serialization.json.JsonPrimitive)?.content ?: continue
                val v = e["v"] ?: continue
                runCatching {
                    val prim = v as? kotlinx.serialization.json.JsonPrimitive
                    when (t) {
                        "s" -> p[stringPreferencesKey(name)] = prim!!.content
                        "i" -> p[intPreferencesKey(name)] = prim!!.content.toInt()
                        "l" -> p[longPreferencesKey(name)] = prim!!.content.toLong()
                        "b" -> p[booleanPreferencesKey(name)] = prim!!.content.toBooleanStrict()
                        "f" -> p[androidx.datastore.preferences.core.floatPreferencesKey(name)] = prim!!.content.toFloat()
                        "d" -> p[androidx.datastore.preferences.core.doublePreferencesKey(name)] = prim!!.content.toDouble()
                        "ss" -> p[stringSetPreferencesKey(name)] =
                            (v as kotlinx.serialization.json.JsonArray).map { (it as kotlinx.serialization.json.JsonPrimitive).content }.toSet()
                    }
                }
            }
        }
    }

    suspend fun clearNudgeLog() = context.dataStore.edit { p ->
        p.remove(K.nPlanDate); p.remove(K.nCount); p.remove(K.nPosted); p.remove(K.nDismissed); p.remove(K.nMorning)
    }
}
