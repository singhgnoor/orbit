package com.gurnoor.orbit.ui.screens.dump

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.gurnoor.orbit.domain.SpeechRoute
import com.gurnoor.orbit.domain.SpeechRoute.Engine
import java.util.Locale

/**
 * Hold-to-talk wrapper around Android's SpeechRecognizer.
 * Online: the default service (Google) with server-side recognition — much more accurate.
 * Offline, or if the server fails mid-hold: the on-device recogniser (Android 12+), else the
 * default service told to prefer offline. Routing rules live in [SpeechRoute].
 * Must be used from the main thread.
 */
class Speech(private val context: Context, private val onText: (text: String, final: Boolean) -> Unit, private val onEnd: () -> Unit) {
    private var recognizer: SpeechRecognizer? = null
    private var holding = false

    val available: Boolean get() = SpeechRecognizer.isRecognitionAvailable(context)

    fun start() {
        holding = true
        listen(SpeechRoute.first(isOnline()))
    }

    private fun listen(engine: Engine) {
        stop()
        val r = when {
            engine == Engine.ONLINE -> SpeechRecognizer.createSpeechRecognizer(context)
            Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context) ->
                SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            else -> SpeechRecognizer.createSpeechRecognizer(context)
        }
        r.setRecognitionListener(object : RecognitionListener {
            // Ignore late callbacks from a recogniser we've already replaced.
            private val current get() = recognizer === r
            override fun onPartialResults(partial: Bundle) { if (current) best(partial)?.let { onText(it, false) } }
            override fun onResults(results: Bundle) {
                if (!current) return
                best(results)?.let { onText(it, true) }
                onEnd()
            }
            override fun onError(error: Int) {
                if (!current) return
                val next = SpeechRoute.afterError(engine, error, holding)
                if (next != null) listen(next) else onEnd()
            }
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        recognizer = r
        r.startListening(
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, engine == Engine.OFFLINE),
        )
    }

    /** Releasing the mic: ask for the final result. */
    fun finish() {
        holding = false
        recognizer?.stopListening()
    }

    fun stop() {
        recognizer?.destroy()
        recognizer = null
    }

    private fun isOnline(): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private fun best(b: Bundle): String? = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }
}
