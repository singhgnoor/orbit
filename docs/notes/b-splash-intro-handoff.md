# (b) Splash → intro handoff

**Goal.** The system splash (animated mark on paper) flows into the Compose intro (mark rises, wordmark and tagline appear) with no visible jump. The whole sequence stays under 1.8 s.

**Sequence.**
1. `MainActivity.onCreate` calls `installSplashScreen()` *before* `super.onCreate`. That is what swaps `Theme.Orbit.Starting` for `Theme.Orbit`.
2. `setKeepOnScreenCondition { !vm.ready && elapsed < 800ms }`. `ready` flips when the start state has loaded on a background dispatcher: onboarding done, today's plan (Today vs fresh start) and when the intro last played. The 800 ms cap means a slow disk never holds the splash longer than the AVD itself.
3. `setOnExitAnimationListener { provider -> … }`. Read `provider.iconView`'s on-screen bounds with `getLocationOnScreen` plus its width and height. The animated icon fills that view on the 108-unit adaptive grid. Pass the bounds into Compose state as an `IntroOrigin`.
4. Compose draws `IntroOverlay` full-screen on paper (the same colour as the splash background) and paints `ic_launcher_foreground` into exactly that rect. The overlay converts screen coordinates to its own coordinates with `boundsInWindow` / `positionOnScreen`, so the offset is still subtracted even though both are edge-to-edge. On the overlay's **first drawn frame** (`withFrameNanos`) it calls `provider.remove()`. The system view vanishes behind a pixel-identical copy.
5. The intro animates on Compose clocks: the mark moves up 56 dp and scales to 0.72 (360 ms, fast-out-slow-in); then "Orbit" in Fraunces Light 44 sp fades and rises 8 dp (300 ms); the tagline follows 120 ms later; then a 450 ms hold, then a 250 ms crossfade to the start screen. That totals about 1.5 s after the splash, which keeps it short.

**Skipping.** The intro is skipped when any of these is true:
- the intent carries a deep link (notification or widget);
- `Settings.Global.ANIMATOR_DURATION_SCALE == 0`;
- the intro has played before (`introPlayedAt` in DataStore). It belongs to the first launch only.

When it's skipped, the exit listener fades the splash out (160 ms) and calls `provider.remove()`, and the start screen is already composed underneath. A tap anywhere on the overlay jumps straight to the crossfade.

**Edge cases.**
- If the exit listener never runs (process restored, or a configuration change), there is no origin and no overlay is shown.
- If `iconView` is zero-sized (some OEMs), the mark is drawn centred at the standard 288 dp splash icon size instead.
- Android 10–11 use the compat static icon. Same flow, no AVD.
- The app content is composed under the overlay from the start, so the crossfade never reveals a blank frame.
