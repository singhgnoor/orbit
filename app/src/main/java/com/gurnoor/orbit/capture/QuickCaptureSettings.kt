package com.gurnoor.orbit.capture

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.speech.RecognitionService
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.gurnoor.orbit.R
import com.gurnoor.orbit.data.Settings
import com.gurnoor.orbit.domain.CaptureMode
import com.gurnoor.orbit.domain.CaptureVia
import com.gurnoor.orbit.ui.components.OrbitIcons
import com.gurnoor.orbit.ui.components.SectionHeader
import com.gurnoor.orbit.ui.screens.settings.GroupDivider
import com.gurnoor.orbit.ui.screens.settings.OrbitSwitch
import com.gurnoor.orbit.ui.screens.settings.SettingsGroup
import com.gurnoor.orbit.ui.screens.settings.SettingsRow
import com.gurnoor.orbit.ui.theme.OrbitTheme

/** Speech language options (QUICK_CAPTURE_SPEC §4); "" = the device default. */
private val LANGUAGES = listOf("en-IN" to R.string.qc_lang_en_in, "en-US" to R.string.qc_lang_en_us, "hi-IN" to R.string.qc_lang_hi, "" to R.string.qc_lang_device)

private fun recognitionServices(context: Context): List<Pair<String, String>> =
    context.packageManager.queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0).map { ri ->
        ComponentName(ri.serviceInfo.packageName, ri.serviceInfo.name).flattenToString() to ri.loadLabel(context.packageManager).toString()
    }

fun hasMicPermission(context: Context) =
    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

/** Settings → Quick capture (QUICK_CAPTURE_SPEC 6.9). */
fun LazyListScope.quickCaptureSettings(s: Settings, onUpdate: ((Settings) -> Settings) -> Unit) {
    item(key = "quick-capture") {
        val context = LocalContext.current
        var mic by remember { mutableStateOf(hasMicPermission(context)) }
        var manualHint by remember { mutableStateOf(false) }
        LifecycleResumeEffect(Unit) { mic = hasMicPermission(context); onPauseOrDispose { } }
        val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { mic = it }
        val services = remember { recognitionServices(context) }

        SectionHeader(stringResource(R.string.qc_settings_header))
        Spacer(Modifier.height(OrbitTheme.spacing.xs))
        SettingsGroup {
            SettingsRow(
                stringResource(R.string.qc_add_tile),
                caption = if (manualHint) stringResource(R.string.qc_add_tile_manual) else null,
                icon = OrbitIcons.Plus,
                onClick = {
                    onUpdate { it.copy(tileAddPromptShown = true) }
                    if (!DumpTileService.requestAdd(context)) manualHint = true
                },
            )
            GroupDivider()
            SettingsRow(
                stringResource(R.string.qc_widget_title),
                caption = stringResource(R.string.qc_widget_description),
                icon = OrbitIcons.Mic,
                onClick = {
                    val awm = android.appwidget.AppWidgetManager.getInstance(context)
                    if (awm.isRequestPinAppWidgetSupported) awm.requestPinAppWidget(ComponentName(context, DumpWidgetReceiver::class.java), null, null)
                },
            )
            GroupDivider()
            SettingsRow(
                stringResource(if (mic) R.string.qc_mic_allowed else R.string.qc_mic_off),
                onClick = if (mic) null else ({ ask.launch(Manifest.permission.RECORD_AUDIO) }),
                trailing = if (mic) null else ({ Text(stringResource(R.string.qc_mic_allow), style = OrbitTheme.type.label, color = OrbitTheme.colors.textPowder) }),
            )
            GroupDivider()
            val langIndex = LANGUAGES.indexOfFirst { it.first == s.speechLanguage }.coerceAtLeast(0)
            SettingsRow(
                stringResource(R.string.qc_language), stringResource(LANGUAGES[langIndex].second), mono = false,
                onClick = { onUpdate { it.copy(speechLanguage = LANGUAGES[(langIndex + 1) % LANGUAGES.size].first) } },
            )
            GroupDivider()
            SettingsRow(
                stringResource(R.string.qc_on_device), caption = stringResource(R.string.qc_on_device_sub),
                trailing = { OrbitSwitch(s.preferOnDeviceSpeech, { v -> onUpdate { it.copy(preferOnDeviceSpeech = v) } }, stringResource(R.string.qc_on_device)) },
            )
            GroupDivider()
            val options = listOf<Pair<String?, String>>(null to stringResource(R.string.qc_engine_default)) + services
            val engineIndex = options.indexOfFirst { it.first == s.speechServiceComponent }.coerceAtLeast(0)
            SettingsRow(
                stringResource(R.string.qc_engine), options[engineIndex].second, mono = false,
                onClick = { onUpdate { it.copy(speechServiceComponent = options[(engineIndex + 1) % options.size].first) } },
            )
        }
    }
}

/** Debug rows (QUICK_CAPTURE_SPEC 6.9). */
@Composable
fun QuickCaptureDebug(s: Settings, onUpdate: ((Settings) -> Settings) -> Unit) {
    val context = LocalContext.current
    Spacer(Modifier.height(OrbitTheme.spacing.sm))
    SettingsGroup {
        SettingsRow(stringResource(R.string.qc_debug_voice), icon = OrbitIcons.Mic, onClick = {
            context.startActivity(QuickCaptureActivity.intent(context, CaptureMode.VOICE, CaptureVia.SHORTCUT))
        })
        GroupDivider()
        SettingsRow(stringResource(R.string.qc_debug_type), icon = OrbitIcons.Keyboard, onClick = {
            context.startActivity(QuickCaptureActivity.intent(context, CaptureMode.TYPE, CaptureVia.SHORTCUT))
        })
        GroupDivider()
        SettingsRow(stringResource(R.string.qc_debug_locked), icon = OrbitIcons.Lock, onClick = {
            context.startActivity(QuickCaptureActivity.intent(context, CaptureMode.VOICE, CaptureVia.TILE, forceLocked = true))
        })
        GroupDivider()
        val fakes = listOf(null to R.string.qc_debug_fake_off, FakeSpeechSource.SAMPLE to R.string.qc_debug_fake_sample,
            FakeSpeechSource.NOTHING to R.string.qc_debug_fake_nothing, FakeSpeechSource.NETWORK to R.string.qc_debug_fake_network)
        val i = fakes.indexOfFirst { it.first == s.debugFakeSpeech }.coerceAtLeast(0)
        SettingsRow(stringResource(R.string.qc_debug_fake), stringResource(fakes[i].second), mono = false, onClick = {
            onUpdate { it.copy(debugFakeSpeech = fakes[(i + 1) % fakes.size].first) }
        })
    }
}
