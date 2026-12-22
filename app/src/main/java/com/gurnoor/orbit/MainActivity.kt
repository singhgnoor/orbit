package com.gurnoor.orbit

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings as SystemSettings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.splashscreen.SplashScreenViewProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.ui.OrbitRoot
import com.gurnoor.orbit.ui.screens.intro.IntroOverlay
import com.gurnoor.orbit.ui.theme.OrbitTheme
import com.gurnoor.orbit.ui.theme.FontWarmUp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where the app should open, from a notification or the widget. */
enum class DeepLink { TODAY, PLAN, LOG, LOG_MORNING, LOG_EVENING, PICK_ONE }

/** Loads what the first screen needs while the system splash is still up. */
class StartViewModel(private val container: AppContainer) : ViewModel() {
    val ready = MutableStateFlow(false)
    var onboardingDone = true
        private set
    var introPlayedAt = 0L
        private set

    init {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val s = container.settings.settings.first()
                container.clock.apply(s)
                // Fonts are read from the APK on first use; do it here rather than in the first frame.
                launch { FontWarmUp.run(container.appContext) }
                onboardingDone = s.onboardingDone
                introPlayedAt = s.introPlayedAt
                // Opening Room and running rollover here means Today renders its real state at once.
                container.rollover()
                container.db.plans().planOnce(container.clock.today())
            }
            ready.value = true
        }
    }

    fun markIntroPlayed() {
        container.scope.launch { container.settings.update { it.copy(introPlayedAt = System.currentTimeMillis()) } }
    }
}

class MainActivity : ComponentActivity() {

    private val startVm: StartViewModel by viewModels {
        object : androidx.lifecycle.ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = StartViewModel(container) as T
        }
    }

    private var introOrigin by mutableStateOf<Rect?>(null)
    private var showIntro by mutableStateOf(false)
    private var splashProvider: SplashScreenViewProvider? = null
    private var deepLink by mutableStateOf<DeepLink?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        // Must run before super.onCreate: swaps Theme.Orbit.Starting for Theme.Orbit.
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        // Dark icons on paper for both system bars; content draws behind them.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )

        deepLink = parseDeepLink(intent)
        debugSeed(intent)
        val launchedAt = SystemClock.uptimeMillis()
        // Hold the splash only until the start state is ready, never past 800 ms.
        splash.setKeepOnScreenCondition { !startVm.ready.value && SystemClock.uptimeMillis() - launchedAt < 800 }

        splash.setOnExitAnimationListener { provider ->
            if (savedInstanceState == null && shouldPlayIntro()) {
                val icon = provider.iconView
                val loc = IntArray(2)
                icon.getLocationOnScreen(loc)
                introOrigin = Rect(loc[0].toFloat(), loc[1].toFloat(), (loc[0] + icon.width).toFloat(), (loc[1] + icon.height).toFloat())
                splashProvider = provider
                showIntro = true
                startVm.markIntroPlayed()
            } else {
                // The mark melts into the screen instead of being cut off.
                provider.view.animate().alpha(0f).setDuration(SPLASH_FADE_MS).withEndAction { provider.remove() }.start()
            }
        }

        setContent {
            OrbitTheme {
                Box(Modifier.fillMaxSize()) {
                    OrbitRoot(
                        container = container,
                        onboardingDone = startVm.onboardingDone,
                        deepLink = deepLink,
                        onDeepLinkHandled = { deepLink = null },
                    )
                    if (showIntro) {
                        IntroOverlay(
                            origin = introOrigin,
                            onFirstFrame = { splashProvider?.remove(); splashProvider = null },
                            onFinished = { showIntro = false },
                        )
                    }
                }
            }
        }
    }

    // launchMode=singleTop: taps on notifications/widget while open arrive here.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        debugSeed(intent)
        parseDeepLink(intent)?.let { deepLink = it }
    }

    /** Debug only: `am start ... --ez orbit_seed true` recreates the Figma sample data. */
    private fun debugSeed(intent: Intent?) {
        // Orbit dev only: the real app (also a debug build) never accepts these.
        if (BuildConfig.BUILD_TYPE != "dev") return
        // V1 timing spike: a short check-in limit and a check-in app, set from adb.
        if (intent?.hasExtra("orbit_checkin_seconds") == true) {
            val sec = intent.getIntExtra("orbit_checkin_seconds", -1); intent.removeExtra("orbit_checkin_seconds")
            container.scope.launch { container.settings.update { it.copy(debugCheckInSeconds = sec.takeIf { v -> v > 0 }) } }
        }
        intent?.getStringExtra("orbit_checkin_pkg")?.let { pkg ->
            intent.removeExtra("orbit_checkin_pkg")
            container.scope.launch {
                val w = container.wellbeing
                w.collect()
                w.app(pkg)?.let { w.dao.setCheckIn(it.id, true) }
                com.gurnoor.orbit.wellbeing.CheckIns.tick(applicationContext)
            }
        }
        if (intent?.getBooleanExtra("orbit_seed", false) == true) {
            intent.removeExtra("orbit_seed")
            container.scope.launch { com.gurnoor.orbit.data.SeedData.seed(container) }
        }
        intent?.getStringExtra("orbit_fire")?.let { kind ->
            intent.removeExtra("orbit_fire")
            container.scope.launch {
                runCatching { com.gurnoor.orbit.notify.NudgeEngine.fire(applicationContext, container, com.gurnoor.orbit.domain.NudgeKind.valueOf(kind), debug = true) }
            }
        }
        if (intent?.getBooleanExtra("orbit_clear", false) == true) {
            intent.removeExtra("orbit_clear")
            container.scope.launch { com.gurnoor.orbit.data.SeedData.clear(container); container.habits.ensureDefaults() }
        }
    }

    override fun onResume() {
        super.onResume()
        // Calendar access can be granted or revoked in system settings while we're away.
        container.calendar.refreshPermission()
        container.calendarService.refreshAccess()
        container.calendarService.resumeRemovals()
        // Crossing 04:00 while the app sits in the background: quietly roll over on return.
        container.scope.launch { container.rollover() }
        // Orbit 3: copy usage events on every app open, and re-arm the check-in tick. After the screen
        // has settled: it reads a lot and would compete with the first frames.
        container.scope.launch {
            delay(CHECK_IN_DELAY_MS)
            com.gurnoor.orbit.wellbeing.CheckIns.tick(applicationContext)
        }
    }

    private fun shouldPlayIntro(): Boolean {
        if (deepLink != null) return false
        val animScale = SystemSettings.Global.getFloat(contentResolver, SystemSettings.Global.ANIMATOR_DURATION_SCALE, 1f)
        if (animScale == 0f) return false
        // Only the very first time: after that, opening Orbit goes straight to the day.
        return startVm.introPlayedAt == 0L
    }

    companion object {
        const val EXTRA_ROUTE = "orbit_route"
        private const val SPLASH_FADE_MS = 160L
        private const val CHECK_IN_DELAY_MS = 2_000L

        fun parseDeepLink(intent: Intent?): DeepLink? =
            when (intent?.getStringExtra(EXTRA_ROUTE)) {
                "plan" -> DeepLink.PLAN
                "today" -> DeepLink.TODAY
                "log" -> DeepLink.LOG
                "log_morning" -> DeepLink.LOG_MORNING
                "log_evening" -> DeepLink.LOG_EVENING
                "pick_one" -> DeepLink.PICK_ONE
                else -> null
            }

        fun intent(context: android.content.Context, link: DeepLink): Intent =
            Intent(context, MainActivity::class.java)
                .putExtra(EXTRA_ROUTE, link.name.lowercase())
                // Reuse the running task instead of stacking a second copy.
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }
}
