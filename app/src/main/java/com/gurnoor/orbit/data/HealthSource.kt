package com.gurnoor.orbit.data

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import com.gurnoor.orbit.domain.Night
import java.time.Duration
import java.time.LocalDate

/**
 * Health Connect, read-only: steps (AUTO_STEPS) and the last sleep session (SleepGuesser source 1).
 * Unavailable, not installed or not granted → null, never an error.
 */
class HealthSource(private val context: Context, private val clock: AppClock) {
    val permissions = setOf(
        HealthPermission.getReadPermission(StepsRecord::class),
        HealthPermission.getReadPermission(SleepSessionRecord::class),
    )

    fun available(): Boolean = runCatching { HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE }.getOrDefault(false)

    private fun client(): HealthConnectClient? = if (available()) runCatching { HealthConnectClient.getOrCreate(context) }.getOrNull() else null

    suspend fun granted(): Set<String> = runCatching { client()?.permissionController?.getGrantedPermissions() }.getOrNull() ?: emptySet()

    suspend fun hasSteps(): Boolean = HealthPermission.getReadPermission(StepsRecord::class) in granted()
    private suspend fun hasSleep(): Boolean = HealthPermission.getReadPermission(SleepSessionRecord::class) in granted()

    /** Steps inside the DayClock day. */
    suspend fun steps(day: LocalDate): Long? {
        val c = client() ?: return null
        if (!hasSteps()) return null
        val dc = clock.dayClock()
        return runCatching {
            c.aggregate(
                AggregateRequest(
                    setOf(StepsRecord.COUNT_TOTAL),
                    TimeRangeFilter.between(clock.toInstant(dc.startOf(day)), clock.toInstant(minOf(dc.endOf(day), clock.now()))),
                ),
            )[StepsRecord.COUNT_TOTAL]
        }.getOrNull()
    }

    /** The latest sleep session that ended in the last 18 h. */
    suspend fun lastSleep(): Night? {
        val c = client() ?: return null
        if (!hasSleep()) return null
        val now = clock.instant()
        return runCatching {
            c.readRecords(ReadRecordsRequest(SleepSessionRecord::class, TimeRangeFilter.between(now.minus(Duration.ofHours(30)), now)))
                .records
                .filter { Duration.between(it.endTime, now) <= Duration.ofHours(18) }
                .maxByOrNull { it.endTime }
                ?.let { Night(clock.toLocal(it.startTime), clock.toLocal(it.endTime)) }
        }.getOrNull()
    }
}
