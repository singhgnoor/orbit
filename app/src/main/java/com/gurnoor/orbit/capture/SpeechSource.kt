package com.gurnoor.orbit.capture

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.gurnoor.orbit.domain.ListenRules
import com.gurnoor.orbit.domain.SpeechFailure
import com.gurnoor.orbit.domain.Transcript
import java.util.Locale

/** What a [SpeechSource] reports. [Partial]/[Final] carry the whole thought so far, not a delta. */
sealed interface SpeechEvent {
    data object Ready : SpeechEvent
    data class Rms(val db: Float) : SpeechEvent
    data class Partial(val text: String) : SpeechEvent
    data class Final(val text: String) : SpeechEvent
    data class Error(val kind: SpeechFailure) : SpeechEvent
}

/** QUICK_CAPTURE_SPEC §5.3. Main thread only. No audio is ever stored. */
interface SpeechSource {
    fun start(onEvent: (SpeechEvent) -> Unit)
    /** Stop and release the mic; no further events. */
    fun cancel()
}

data class SpeechConfig(val languageTag: String, val preferOnDevice: Boolean, val serviceComponent: String?)

/**
 * The real recognizer (docs/notes/k-capture-speech.md). Engine finals are segments: listening
 * restarts straight away and the thought only ends after [ListenRules.PAUSE_MS] with no new words.
 */
class AndroidSpeechSource(private val context: Context, private val config: SpeechConfig) : SpeechSource {
    private enum class Engine { DEFAULT, ON_DEVICE }

    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var engine = Engine.DEFAULT
    private var triedOther = false
    private var done = true
    private var readySeenThisListen = false
    private var readyAt: Long? = null
    private var lastWordsAt: Long? = null
    private val transcript = Transcript()
    private var onEvent: (SpeechEvent) -> Unit = {}
    private var pendingError: Runnable? = null

    private val onDeviceAvailable: Boolean
        get() = Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)

    private val tick = object : Runnable {
        override fun run() {
            if (done) return
            when (ListenRules.decide(SystemClock.elapsedRealtime(), readyAt, lastWordsAt)) {
                ListenRules.Decision.FINISH -> finish(SpeechEvent.Final(transcript.text))
                ListenRules.Decision.NOTHING_HEARD -> finish(SpeechEvent.Error(SpeechFailure.NO_MATCH))
                ListenRules.Decision.KEEP -> main.postDelayed(this, 200)
            }
        }
    }

    override fun start(onEvent: (SpeechEvent) -> Unit) {
        this.onEvent = onEvent
        done = false
        engine = if (onDeviceAvailable && (config.preferOnDevice || !isOnline())) Engine.ON_DEVICE else Engine.DEFAULT
        if (!SpeechRecognizer.isRecognitionAvailable(context) && engine == Engine.DEFAULT && !onDeviceAvailable) {
            finish(SpeechEvent.Error(SpeechFailure.CLIENT)); return
        }
        listen(recreate = true)
        main.postDelayed(tick, 200)
    }

    private fun listen(recreate: Boolean) {
        if (done) return
        readySeenThisListen = false
        val r = if (recreate || recognizer == null) {
            recognizer?.destroy()
            create().also { recognizer = it; it.setRecognitionListener(Listener(it)) }
        } else recognizer!!
        runCatching { r.startListening(intent()) }.onFailure { finish(SpeechEvent.Error(SpeechFailure.CLIENT)) }
    }

    private fun create(): SpeechRecognizer = when {
        engine == Engine.ON_DEVICE && Build.VERSION.SDK_INT >= 31 -> SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        else -> SpeechRecognizer.createSpeechRecognizer(context, config.serviceComponent?.let(ComponentName::unflattenFromString))
    }

    private fun intent() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, config.languageTag.ifBlank { Locale.getDefault().toLanguageTag() })
        .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, ListenRules.PAUSE_MS)
        .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, ListenRules.PAUSE_MS)
        // No on-device recognizer and no network: ask the default service for its offline model.
        .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, engine == Engine.DEFAULT && !isOnline())

    private fun handleError(code: Int) {
        if (done) return
        when {
            ListenRules.isQuietEnd(code) -> listen(recreate = false) // our own timers decide
            !triedOther && ListenRules.worthOtherEngine(code) && otherEngineExists() -> {
                triedOther = true
                engine = if (engine == Engine.DEFAULT) Engine.ON_DEVICE else Engine.DEFAULT
                listen(recreate = true)
            }
            else -> finish(SpeechEvent.Error(ListenRules.failure(code)))
        }
    }

    private fun otherEngineExists(): Boolean = if (engine == Engine.DEFAULT) onDeviceAvailable else SpeechRecognizer.isRecognitionAvailable(context)

    private fun finish(event: SpeechEvent) {
        if (done) return
        done = true
        release()
        onEvent(event)
    }

    override fun cancel() {
        done = true
        release()
    }

    private fun release() {
        main.removeCallbacks(tick)
        pendingError?.let(main::removeCallbacks); pendingError = null
        recognizer?.destroy()
        recognizer = null
    }

    private inner class Listener(private val r: SpeechRecognizer) : RecognitionListener {
        private val current get() = !done && recognizer === r

        override fun onReadyForSpeech(params: Bundle?) {
            if (!current) return
            readySeenThisListen = true
            pendingError?.let(main::removeCallbacks); pendingError = null
            if (readyAt == null) { readyAt = SystemClock.elapsedRealtime(); onEvent(SpeechEvent.Ready) }
        }

        override fun onPartialResults(partial: Bundle) {
            if (!current) return
            if (transcript.partial(best(partial))) {
                lastWordsAt = SystemClock.elapsedRealtime()
                onEvent(SpeechEvent.Partial(transcript.text))
            }
        }

        override fun onResults(results: Bundle) {
            if (!current) return
            if (transcript.segment(best(results))) lastWordsAt = SystemClock.elapsedRealtime()
            if (!transcript.isEmpty) onEvent(SpeechEvent.Partial(transcript.text))
            listen(recreate = false) // keep listening; the pause timer ends the thought
        }

        override fun onError(error: Int) {
            if (!current) return
            if (!readySeenThisListen) {
                // QC0: Google sometimes reports 11 before a normal ready. Wait briefly before believing it.
                val run = Runnable { pendingError = null; if (current) handleError(error) }
                pendingError?.let(main::removeCallbacks)
                pendingError = run
                main.postDelayed(run, ListenRules.PRE_READY_GRACE_MS)
            } else handleError(error)
        }

        override fun onRmsChanged(rmsdB: Float) { if (current) onEvent(SpeechEvent.Rms(rmsdB)) }
        override fun onBeginningOfSpeech() = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun best(b: Bundle): String = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()

    private fun isOnline(): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }
}

/** Debug + tests: replays a script. Keys match Settings.debugFakeSpeech. */
class FakeSpeechSource(private val script: String) : SpeechSource {
    private val main = Handler(Looper.getMainLooper())
    private val posted = mutableListOf<Runnable>()

    override fun start(onEvent: (SpeechEvent) -> Unit) {
        steps().forEach { (at, e) -> Runnable { onEvent(e) }.also { posted += it; main.postDelayed(it, at) } }
    }

    override fun cancel() { posted.forEach(main::removeCallbacks); posted.clear() }

    fun steps(): List<Pair<Long, SpeechEvent>> = when (script) {
        NOTHING -> listOf(150L to SpeechEvent.Ready, 2_500L to SpeechEvent.Error(SpeechFailure.NO_MATCH))
        NETWORK -> listOf(
            150L to SpeechEvent.Ready, 700L to SpeechEvent.Partial("CS203 quiz tomorrow"),
            1_400L to SpeechEvent.Error(SpeechFailure.NETWORK),
        )
        else -> listOf(
            150L to SpeechEvent.Ready,
            600L to SpeechEvent.Partial("CS203 quiz"),
            1_100L to SpeechEvent.Partial("CS203 quiz tomorrow at 10"),
            1_700L to SpeechEvent.Partial("CS203 quiz tomorrow at 10 — revise the LUT"),
            2_200L to SpeechEvent.Partial(SAMPLE_TEXT),
            3_700L to SpeechEvent.Final(SAMPLE_TEXT),
        )
    }

    companion object {
        const val SAMPLE = "SAMPLE"
        const val NOTHING = "NOTHING"
        const val NETWORK = "NETWORK"
        const val SAMPLE_TEXT = "CS203 quiz tomorrow at 10 — revise the LUT slides before"
    }
}
