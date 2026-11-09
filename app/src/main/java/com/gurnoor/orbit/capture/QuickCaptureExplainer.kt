package com.gurnoor.orbit.capture

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.gurnoor.orbit.R
import com.gurnoor.orbit.ui.components.ButtonStyle
import com.gurnoor.orbit.ui.components.OrbitButton
import com.gurnoor.orbit.ui.components.OrbitSheet
import com.gurnoor.orbit.ui.theme.OrbitTheme

/**
 * The one quick-capture explainer (QUICK_CAPTURE_SPEC 6.9): mic first, then the tile offer
 * once. Answering either way marks it done; it never comes back (Settings has the same rows).
 */
@Composable
fun QuickCaptureExplainer(onDone: () -> Unit) {
    val context = LocalContext.current
    var micStep by remember { mutableStateOf(!hasMicPermission(context)) }
    val canAddTile = Build.VERSION.SDK_INT >= 33
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (canAddTile) micStep = false else onDone()
    }
    OrbitSheet(onDismiss = onDone) {
        Text(stringResource(R.string.qc_explain_title), style = OrbitTheme.type.titleMd, color = OrbitTheme.colors.textPrimary)
        Spacer(Modifier.height(OrbitTheme.spacing.xs))
        Text(stringResource(R.string.qc_explain_body), style = OrbitTheme.type.bodyMd, color = OrbitTheme.colors.textSecondary)
        Spacer(Modifier.height(OrbitTheme.spacing.xl))
        if (micStep) {
            OrbitButton(stringResource(R.string.qc_explain_allow), { ask.launch(Manifest.permission.RECORD_AUDIO) }, Modifier.fillMaxWidth())
        } else if (canAddTile) {
            OrbitButton(stringResource(R.string.qc_add_tile), { DumpTileService.requestAdd(context); onDone() }, Modifier.fillMaxWidth(), style = ButtonStyle.Raised)
        }
        Spacer(Modifier.height(OrbitTheme.spacing.xs))
        OrbitButton(stringResource(R.string.qc_explain_later), onDone, Modifier.fillMaxWidth(), style = ButtonStyle.Calm)
    }
}
