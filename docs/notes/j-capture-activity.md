# (j) Quick capture — the capture activity

**Task and window.** `capture.QuickCaptureActivity` is its own task: `taskAffinity=""`, `singleTask`, `excludeFromRecents`, `exported=false`. Theme `Theme.Orbit.Capture` is translucent with a transparent background, no window animation and no splash, so whatever is behind (home screen, lock screen) stays visible under our own 0.30 scrim. `windowSoftInputMode="adjustResize|stateHidden"`; the sheet pads itself with `imePadding()`. Edge to edge, so the sheet runs under the nav bar and pads with `navigationBarsPadding()`.

**Show when locked.** Both `android:showWhenLocked="true"` in the manifest (QC0: One UI decides from the resolved `ActivityInfo`; the runtime call alone shows the bouncer) and `setShowWhenLocked(true)` in `onCreate`. No `setTurnScreenOn`, no `requestDismissKeyguard`: the phone stays locked.

**Startup.** It doesn't touch `MainActivity`, the nav graph or the intro. It gets a narrow `CaptureContainer` (dump add/delete, `DumpCalendar` add/undo, settings, lock state) built from the process `AppContainer`, so the sheet can't read the inbox, notes or plans. The recognizer starts in `onStart`, not on window focus (QC0: focus arrives ~750 ms late over the keyguard; the mic works without it).

**Closing.** The machine reaching `Closed` plays the slide-out (QM1), then calls `finishAndRemoveTask()`, so you land back where you were, never in Orbit. `onStop` while not finishing (power button, home) counts as `Dismiss`: anything heard or typed is saved first. Back, a tap on the scrim and a drag past 25% are also `Dismiss`.

**Process death mid-typing.** The typed text is in `rememberSaveable`; `onStop` saves it anyway, so a kill after `onStop` loses nothing.

**Entry points.** Widget (`actionStartActivity`), tile (`startActivityAndCollapse(PendingIntent)` on 34+), static shortcuts and the Debug rows all use explicit intents with `mode`/`via` extras. A new intent while a session is running is ignored.
