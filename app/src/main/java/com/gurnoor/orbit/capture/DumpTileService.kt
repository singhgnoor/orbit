package com.gurnoor.orbit.capture

import android.app.PendingIntent
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.gurnoor.orbit.R
import com.gurnoor.orbit.domain.CaptureMode
import com.gurnoor.orbit.domain.CaptureVia

/**
 * Q5 · "Dump" in Quick Settings (QUICK_CAPTURE_SPEC 6.6). A launcher, not a switch: always
 * inactive. Opens the capture sheet straight over the lock screen; the phone stays locked.
 * Not directBootAware on purpose (docs/notes/l-lock-boundary.md).
 */
class DumpTileService : TileService() {

    override fun onStartListening() {
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            label = getString(R.string.qc_tile_label)
            subtitle = getString(R.string.qc_tile_subtitle)
            updateTile()
        }
    }

    override fun onClick() {
        if (!LockState.unlockedSinceBoot(this)) {
            // Safety net: the system asks for the PIN once, then the sheet opens.
            unlockAndRun { open() }
        } else {
            open() // no unlockAndRun: show-when-locked puts the sheet over the keyguard
        }
    }

    private fun open() {
        val intent = QuickCaptureActivity.intent(this, CaptureMode.VOICE, CaptureVia.TILE)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    companion object {
        /** "Add Dump to Quick Settings": the system's own prompt (API 33+). Returns false when it must be done by hand. */
        fun requestAdd(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < 33) return false
            val sbm = context.getSystemService(StatusBarManager::class.java) ?: return false
            sbm.requestAddTileService(
                ComponentName(context, DumpTileService::class.java),
                context.getString(R.string.qc_tile_label),
                Icon.createWithResource(context, R.drawable.ic_stat_orbit),
                context.mainExecutor,
            ) { }
            return true
        }
    }
}
