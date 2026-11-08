package com.gurnoor.orbit.domain

/**
 * Which recogniser hold-to-talk uses. Google's server-side recognition is far more accurate
 * than the on-device model, so it goes first whenever the phone is online; the offline
 * path (on-device recogniser, or the default service told to prefer offline) is the fallback.
 * Pure Kotlin: error codes mirror android.speech.SpeechRecognizer.ERROR_*.
 */
object SpeechRoute {
    enum class Engine { ONLINE, OFFLINE }

    // android.speech.SpeechRecognizer error codes that mean "the server path failed".
    private const val ERROR_NETWORK_TIMEOUT = 1
    private const val ERROR_NETWORK = 2
    private const val ERROR_SERVER = 4
    private const val ERROR_TOO_MANY_REQUESTS = 10
    private const val ERROR_SERVER_DISCONNECTED = 11
    private const val ERROR_LANGUAGE_NOT_SUPPORTED = 12
    private const val ERROR_LANGUAGE_UNAVAILABLE = 13
    private val serverFailures = setOf(
        ERROR_NETWORK_TIMEOUT, ERROR_NETWORK, ERROR_SERVER, ERROR_TOO_MANY_REQUESTS,
        ERROR_SERVER_DISCONNECTED, ERROR_LANGUAGE_NOT_SUPPORTED, ERROR_LANGUAGE_UNAVAILABLE,
    )

    fun first(online: Boolean): Engine = if (online) Engine.ONLINE else Engine.OFFLINE

    /**
     * After [error] on [engine]: the engine to retry with, or null to just stop.
     * Only a server-side failure while the mic is still held switches to offline;
     * "heard nothing" and friends end quietly, and offline never loops back.
     */
    fun afterError(engine: Engine, error: Int, holding: Boolean): Engine? =
        if (engine == Engine.ONLINE && holding && error in serverFailures) Engine.OFFLINE else null
}
