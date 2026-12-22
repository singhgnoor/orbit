package com.gurnoor.orbit.data

import com.gurnoor.orbit.domain.ContestFeed
import com.gurnoor.orbit.domain.Division
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant

/**
 * Codeforces contest.list → ContestCache (CALENDAR_SPEC 5.9). The third and last allowed
 * network call. On any failure nothing changes and nothing is shown: the old cache stays.
 */
class ContestRepository(private val db: OrbitDatabase, private val settings: SettingsStore) {
    private val lock = Mutex()
    @Volatile private var lastFetch = 0L

    val cache: Flow<List<ContestFeed.Cached>> = db.calendar().contests().map { rows -> rows.map { it.toCached() } }

    /** Throttled to once per 10 minutes (opening Plan repeatedly costs nothing). */
    suspend fun refresh(force: Boolean = false) = lock.withLock {
        if (!settings.current().suggestContests) return@withLock
        val now = System.currentTimeMillis()
        if (!force && now - lastFetch < 10 * 60_000) return@withLock
        lastFetch = now
        val json = withContext(Dispatchers.IO) {
            runCatching {
                val conn = URL(ContestFeed.URL).openConnection() as HttpURLConnection
                conn.connectTimeout = 8_000
                conn.readTimeout = 10_000
                try {
                    if (conn.responseCode != 200) null else conn.inputStream.bufferedReader().use { it.readText() }
                } finally { conn.disconnect() }
            }.getOrNull()
        } ?: return@withLock
        val at = Instant.now()
        val parsed = ContestFeed.parse(json, at) ?: return@withLock
        save(parsed, at)
    }

    /** For the hourly worker: the list is large and changes slowly. */
    suspend fun refreshIfOlderThan(age: java.time.Duration) {
        val last = db.calendar().contestsFetchedAt()
        if (last == null || last.isBefore(Instant.now().minus(age))) refresh()
    }

    /** Upserts while keeping each contest's dismissedAt. */
    suspend fun save(list: List<ContestFeed.Contest>, at: Instant) {
        val dao = db.calendar()
        val rows = list.map { c ->
            ContestCacheEntity(
                contestId = c.id, name = c.name, startAt = c.startAt, durationSec = c.durationSec,
                divisions = c.divisions.map { it.name }.toSet(), dismissedAt = dao.contest(c.id)?.dismissedAt, fetchedAt = at,
            )
        }
        dao.upsertContests(rows)
        dao.pruneContests(at.minusSeconds(86_400))
    }

    suspend fun dismiss(id: Long) = db.calendar().dismissContest(id, Instant.now())
}

fun ContestCacheEntity.toCached() = ContestFeed.Cached(
    ContestFeed.Contest(contestId, name, startAt, durationSec, divisions.mapNotNull { runCatching { Division.valueOf(it) }.getOrNull() }.toSet()),
    dismissedAt,
)
