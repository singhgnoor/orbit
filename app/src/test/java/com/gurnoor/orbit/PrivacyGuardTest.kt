package com.gurnoor.orbit

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * ORBIT_3_SPEC §2.1 and §11.2: usage data never leaves the phone. Scans the source tree:
 * files with network code must not refer to the wellbeing package, and the wellbeing package
 * must not use network code or Log.
 */
class PrivacyGuardTest {
    private val root: File = listOf(File("src/main/java"), File("app/src/main/java")).first { it.exists() }
    private val sources = root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    private val networkMarkers = listOf(
        "java.net.", "HttpURLConnection", "URLConnection", "okhttp", "Socket(", "ktor", "retrofit",
        "openConnection", "URL(", "android.net.http", "WebView",
    )

    private fun isWellbeing(f: File) = f.path.replace('\\', '/').contains("/com/gurnoor/orbit/wellbeing/")

    @Test fun sourcesWereFound() {
        assertTrue("no sources under $root", sources.size > 50)
        assertTrue(sources.any(::isWellbeing))
    }

    @Test fun networkFilesNeverTouchWellbeing() {
        val known = setOf("Notion.kt", "ContestRepository.kt", "AutoAnchorSync.kt")
        val networkFiles = sources.filter { f -> f.name in known || networkMarkers.any { f.readText().contains(it) } }
        assertTrue("expected the known network files", networkFiles.map { it.name }.containsAll(known))
        val offenders = networkFiles.filter { f ->
            val t = f.readText()
            t.contains("wellbeing", ignoreCase = true) || t.contains("Wellbeing") || t.contains("usage_events") || t.contains("UsageEvents")
        }
        assertTrue("network files refer to usage data: ${offenders.map { it.name }}", offenders.isEmpty())
    }

    @Test fun wellbeingHasNoNetworkAndNoLogging() {
        val offenders = sources.filter(::isWellbeing).mapNotNull { f ->
            val t = f.readText()
            val bad = (networkMarkers + listOf("android.util.Log", "Log.d(", "Log.i(", "Log.w(", "Log.e(", "Log.v(", "println(", "printStackTrace", "Timber"))
                .filter { t.contains(it) }
            if (bad.isEmpty()) null else "${f.name}: $bad"
        }
        assertTrue("wellbeing package uses network or logging: $offenders", offenders.isEmpty())
    }

    @Test fun noFileOutsideWellbeingLogsUsageData() {
        val offenders = sources.filterNot(::isWellbeing).filter { f ->
            val t = f.readText()
            t.contains("android.util.Log") && (t.contains("wellbeing") || t.contains("UsageEvents"))
        }
        assertTrue("logging near usage data: ${offenders.map { it.name }}", offenders.isEmpty())
    }

    /** ORBIT_3_1_SPEC §2: commitments and decisions never reach the network, a calendar, a notification, the widget or logs. */
    @Test fun commitmentsAndDecisionsStayInOrbit() {
        val words = Regex("commitment|Decision(Entity|Dao|Repository|Draft|Outcome|Lock)|\\.decisions\\b|decision_notes", RegexOption.IGNORE_CASE)
        val outward = sources.filter { f ->
            val path = f.path.replace('\\', '/')
            f.name in setOf("Notion.kt", "ContestRepository.kt", "AutoAnchorSync.kt", "CalendarProvider.kt", "CalendarService.kt", "CalendarRepository.kt", "DumpCalendar.kt", "TimetableRepository.kt") ||
                "/notify/" in path || "/widget/" in path || "/capture/" in path || "/wellbeing/" in path ||
                f.readText().let { t -> networkMarkers.any { it in t } || "android.util.Log" in t }
        }
        assertTrue(outward.size >= 12)
        val offenders = outward.filter { words.containsMatchIn(it.readText()) }
        assertTrue("these must not know about commitments or decisions: ${offenders.map { it.name }}", offenders.isEmpty())
    }
}
