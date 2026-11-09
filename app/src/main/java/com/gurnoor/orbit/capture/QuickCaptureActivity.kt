package com.gurnoor.orbit.capture

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.HapticFeedbackConstants
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import com.gurnoor.orbit.BuildConfig
import com.gurnoor.orbit.domain.CalendarOffer
import com.gurnoor.orbit.domain.CaptureMachine
import com.gurnoor.orbit.domain.CaptureMachine.Effect
import com.gurnoor.orbit.domain.CaptureMachine.Event
import com.gurnoor.orbit.domain.CaptureMachine.State
import com.gurnoor.orbit.domain.CaptureMode
import com.gurnoor.orbit.domain.CaptureVia
import com.gurnoor.orbit.domain.SpeechFailure
import com.gurnoor.orbit.ui.theme.OrbitTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The one entry point for the widget, the Quick Settings tile and the app shortcuts
 * (QUICK_CAPTURE_SPEC §6.1, docs/notes/j-capture-activity.md). Its own task over whatever
 * is behind; shows over the lock screen without unlocking; closes back to where you were.
 */
class QuickCaptureActivity : ComponentActivity() {

    private var session by mutableStateOf<CaptureMachine.Session?>(null)
    private var rms by mutableFloatStateOf(0f)
    private var chip by mutableStateOf(ChipState())
    private var closing by mutableStateOf(false)
    private var locked by mutableStateOf(false)

    private var container: CaptureContainer? = null
    private var speech: SpeechSource? = null
    private var via = CaptureVia.SHORTCUT
    private var savedId: CompletableDeferred<Long?>? = null
    private var autoClose: Job? = null

    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) dispatch(Event.MicGranted)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true) // with android:showWhenLocked in the manifest (QC0). Never dismisses the keyguard.
        WindowCompat.setDecorFitsSystemWindows(window, false)

        val unlockedSinceBoot = LockState.unlockedSinceBoot(this)
        locked = intent.getBooleanExtra(EXTRA_FORCE_LOCKED, false) && BuildConfig.DEBUG || LockState.isLocked(this)
        via = runCatching { CaptureVia.valueOf(intent.getStringExtra(EXTRA_VIA).orEmpty()) }.getOrDefault(CaptureVia.SHORTCUT)
        val mode = runCatching { CaptureMode.valueOf(intent.getStringExtra(EXTRA_MODE).orEmpty()) }.getOrDefault(CaptureMode.VOICE)
        // Before the first unlock nothing in credential-encrypted storage may be touched.
        if (unlockedSinceBoot) container = CaptureContainer.from(this)

        val start = CaptureMachine.start(mode, hasMic(), locked, unlockedSinceBoot)
        session = start.session
        // Effects (StartListening) run in onStart, once settings are read.
        pendingStartEffects = start.effects

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = dispatch(Event.Dismiss)
        })

        setContent {
            OrbitTheme {
                val s = session ?: return@OrbitTheme
                CaptureScreen(
                    state = s.state,
                    locked = locked,
                    hasMic = s.hasMic,
                    rms = rms,
                    chip = chip,
                    closing = closing,
                    touched = s.touched,
                    onExited = { finishAndRemoveTask() },
                    actions = CaptureActions(
                        onDismiss = { dispatch(Event.Dismiss) },
                        onTypeInstead = { dispatch(Event.TypeInstead) },
                        onTapMic = { dispatch(Event.TapMic) },
                        onTextChanged = { dispatch(Event.TextChanged(it)) },
                        onSubmit = { dispatch(Event.Submit) },
                        onUndo = { dispatch(Event.Undo) },
                        onTouch = { dispatch(Event.Touch) },
                        onAllowMic = { micPermission.launch(Manifest.permission.RECORD_AUDIO) },
                        onAddToCalendar = ::addToCalendar,
                        onRemoveFromCalendar = ::removeFromCalendar,
                    ),
                )
            }
        }
    }

    private var pendingStartEffects: List<Effect> = emptyList()

    override fun onStart() {
        super.onStart()
        // QC0: start the recognizer here, not on window focus (focus arrives ~750 ms late over the keyguard).
        val effects = pendingStartEffects
        pendingStartEffects = emptyList()
        if (effects.isNotEmpty()) lifecycleScope.launch { prepareSpeech(); run(effects) }
    }

    override fun onResume() {
        super.onResume()
        if (!intent.getBooleanExtra(EXTRA_FORCE_LOCKED, false)) locked = LockState.isLocked(this)
    }

    /** Power button, home, another app: a thought is never lost. */
    override fun onStop() {
        super.onStop()
        if (isChangingConfigurations || isFinishing) return
        if (session?.state !is State.Closed) dispatch(Event.Dismiss)
        // No frames run while stopped, so don't wait for the slide-out.
        finishAndRemoveTask()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent) // a session is in progress: ignore the new tap.
    }

    override fun onDestroy() {
        speech?.cancel()
        speech = null
        super.onDestroy()
    }

    private suspend fun prepareSpeech() {
        if (speech != null) return
        val s = container?.settings()
        val fake = s?.debugFakeSpeech?.takeIf { BuildConfig.DEBUG }
        speech = if (fake != null) FakeSpeechSource(fake)
        else AndroidSpeechSource(this, SpeechConfig(s?.speechLanguage ?: "en-IN", s?.preferOnDeviceSpeech ?: false, s?.speechServiceComponent))
    }

    private fun hasMic() = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun dispatch(e: Event) {
        val s = session ?: return
        val step = CaptureMachine.reduce(s, e)
        session = step.session
        run(step.effects)
        if (step.session.state is State.Closed && !closing) {
            speech?.cancel()
            closing = true
        }
    }

    private fun run(effects: List<Effect>) = effects.forEach { effect ->
        when (effect) {
            Effect.StartListening -> lifecycleScope.launch { prepareSpeech(); speech?.start(::onSpeech) }
            Effect.StopListening -> { speech?.cancel(); rms = 0f }
            is Effect.Save -> save(effect)
            Effect.UndoSave -> {
                val id = savedId ?: return@forEach
                val ledger = chip.ledgerId
                container?.launch { id.await()?.let { undo(it, ledger) } }
            }
            Effect.ScheduleAutoClose -> {
                autoClose?.cancel()
                autoClose = lifecycleScope.launch { delay(CaptureMachine.AUTO_CLOSE_MS); dispatch(Event.AutoCloseElapsed) }
            }
            Effect.CancelAutoClose -> autoClose?.cancel()
        }
    }

    private fun onSpeech(e: SpeechEvent) {
        when (e) {
            SpeechEvent.Ready -> Unit
            is SpeechEvent.Rms -> rms = e.db
            is SpeechEvent.Partial -> dispatch(Event.Partial(e.text))
            is SpeechEvent.Final -> { rms = 0f; dispatch(Event.Final(e.text)) }
            is SpeechEvent.Error -> {
                rms = 0f
                dispatch(if (e.kind == SpeechFailure.NO_MATCH) Event.NothingHeard else Event.SpeechFailed(e.kind))
            }
        }
    }

    /** Saved in the app scope, so a swipe that finishes the activity can't lose it. */
    private fun save(effect: Effect.Save) {
        val c = container ?: return
        val done = CompletableDeferred<Long?>()
        savedId = done
        window.decorView.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.CONTEXT_CLICK)
        val lockedNow = locked
        c.launch {
            val id = runCatching { save(effect.text, effect.byVoice, via) }.getOrNull()
            done.complete(id)
            if (id != null) {
                val offer = runCatching { offerFor(id, lockedNow) }.getOrDefault(CalendarOffer.None)
                if (offer != CalendarOffer.None) withContext(Dispatchers.Main) { dispatch(Event.OfferReady(offer)) }
            }
        }
    }

    private fun addToCalendar() {
        val c = container ?: return
        val offer = (session?.state as? State.Saved)?.offer as? CalendarOffer.Chip ?: return
        if (chip.adding || chip.ledgerId != null || locked) return
        dispatch(Event.Touch) // adding counts as a touch: no auto-close
        chip = chip.copy(adding = true)
        val id = savedId ?: return
        c.launch {
            val itemId = id.await() ?: return@launch
            val ledger = runCatching { addToCalendar(itemId, offer.parsed) }.getOrNull()
            withContext(Dispatchers.Main) { chip = ChipState(adding = false, ledgerId = ledger) }
        }
    }

    private fun removeFromCalendar() {
        val c = container ?: return
        val ledger = chip.ledgerId ?: return
        dispatch(Event.Touch)
        chip = ChipState()
        val id = savedId ?: return
        c.launch { id.await()?.let { removeFromCalendar(it, ledger) } }
    }

    companion object {
        const val EXTRA_MODE = "mode"
        const val EXTRA_VIA = "via"
        /** Debug only: render as if over the lock screen, for screenshots. */
        const val EXTRA_FORCE_LOCKED = "force_locked"

        fun intent(context: Context, mode: CaptureMode, via: CaptureVia, forceLocked: Boolean = false): Intent =
            Intent(context, QuickCaptureActivity::class.java)
                .putExtra(EXTRA_MODE, mode.name)
                .putExtra(EXTRA_VIA, via.name)
                .putExtra(EXTRA_FORCE_LOCKED, forceLocked)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
