package com.gurnoor.orbit.capture

import android.app.KeyguardManager
import android.content.Context
import android.os.UserManager
import com.gurnoor.orbit.OrbitApp
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.data.Settings
import com.gurnoor.orbit.domain.CalendarOffer
import com.gurnoor.orbit.domain.CaptureVia
import com.gurnoor.orbit.domain.ParsedDump
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** QUICK_CAPTURE_SPEC §5.4. Thin; re-read on every resume. */
object LockState {
    fun isLocked(context: Context): Boolean = context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true
    /** Room/DataStore live in credential-encrypted storage: never touch them before the first unlock. */
    fun unlockedSinceBoot(context: Context): Boolean = context.getSystemService(UserManager::class.java)?.isUserUnlocked != false
}

/**
 * Everything the capture sheet may touch, and nothing more (docs/notes/l-lock-boundary.md):
 * add one thought, delete that thought, put that thought on the calendar and take it off again.
 * There is no way from here to read the inbox, notes, plans or other dumps.
 */
class CaptureContainer private constructor(private val c: AppContainer) {

    suspend fun settings(): Settings = c.settings.current()

    suspend fun save(text: String, byVoice: Boolean, via: CaptureVia): Long? {
        c.ensureClock()
        return c.dump.captureQuick(text, byVoice, via)
    }

    /** Parses the saved thought and decides the chip / later note. Sets the pending flag when the app should ask later. */
    suspend fun offerFor(itemId: Long, isLocked: Boolean): CalendarOffer {
        val item = c.db.dump().byId(itemId) ?: return CalendarOffer.None
        val parsed = c.dumpCalendar.parse(item)
        val canWrite = parsed != null && runCatching { c.dumpCalendar.canOffer(item) }.getOrDefault(false)
        val d = CalendarOffer.decide(parsed, isLocked, canWrite, c.settings.current().colourMap)
        if (d.pending) c.dump.setOfferPending(itemId, true)
        return d.offer
    }

    /** "+ Add to calendar" (unlocked only). Returns the ledger id for Undo, or null when nothing was written. */
    suspend fun addToCalendar(itemId: Long, parsed: ParsedDump): Long? {
        val item = c.db.dump().byId(itemId) ?: return null
        val edit = c.dumpCalendar.initialEdit(parsed)
        return c.dumpCalendar.add(item, edit)
    }

    suspend fun removeFromCalendar(itemId: Long, ledgerId: Long) = c.dumpCalendar.undoAdd(itemId, ledgerId)

    /** Undo in the sheet: the thought goes, and its event too if one was added. */
    suspend fun undo(itemId: Long, ledgerId: Long?) {
        if (ledgerId != null) c.calendarService.remove(ledgerId)
        c.dump.deleteById(itemId)
    }

    /** Writes that must outlive the sheet (it may finish the moment the user swipes). */
    fun launch(block: suspend CaptureContainer.() -> Unit): Job = c.scope.launch { block() }

    companion object {
        fun from(context: Context): CaptureContainer = CaptureContainer((context.applicationContext as OrbitApp).container)
    }
}
