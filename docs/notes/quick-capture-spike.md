# Quick capture — QC0 device spike (Samsung M33)

Branch `spike/quick-capture` (throwaway; this copy on main is the canonical one). Run 2026-11-09 against **Orbit dev** only (`com.gurnoor.orbit.dev`); the real app was not installed, opened or touched.

**Device:** Samsung Galaxy M33 5G `SM-M336BU`, **Android 16 (API 36), One UI 8.0** (`ro.build.version.oneui=80000`), build `BP2A.250605.031.A3.M336BUXXSGGZE1`, security patch 2026-02-05. Secure lock (PIN + fingerprint), auto-lock 5 s after screen off. Keyboard: Samsung Keyboard (`honeyboard`).

**Spike:** a bare translucent `QuickCaptureActivity` (manifest `showWhenLocked`, `taskAffinity=""`, `singleTask`, `excludeFromRecents`, `exported=false`, plus `setShowWhenLocked(true)` in `onCreate`) with a live partial-transcript line and a text field, and a bare `DumpTileService` that calls `startActivityAndCollapse(PendingIntent)` (API 34+ overload, immutable, explicit). There's no `unlockAndRun` and no `setTurnScreenOn`. Every timing and recognizer callback is logged as `elapsedRealtime`, so tile and activity timestamps line up. Raw logs: `files/qc_spike.log` in Orbit dev.

---

## 1. Verdict: the tile opens the sheet over the lock screen without a PIN ✅

- I locked the phone (`deviceLocked=1`, `isKeyguardShowing=true`), opened Quick Settings on the lock screen and **really tapped** the Dump tile through the input pipeline (`input tap`, not `cmd statusbar click-tile`).
- The tile logged `isLocked=true isSecure=true`. The sheet appeared over the lock screen wallpaper with no PIN, bouncer or fingerprint prompt.
  - SystemUI: `mKeyguardOccluded = true`, `primaryBouncerShowing=false`.
  - Launch: `BAL_ALLOW_NON_APP_VISIBLE_WINDOW`, so background-activity-launch rules didn't block it.
- Closing the sheet left the phone locked (`isKeyguardShowing=true`, `deviceLocked=1`, focus back on `NotificationShade`).
- **⚠️ The manifest attribute is required.**
  - A variant with *only* the runtime `setShowWhenLocked(true)` (no `android:showWhenLocked` in the manifest) never reached `onCreate`. SystemUI logged `dismissKeyguardThenExecute` and showed the PIN bouncer.
  - One UI decides from the resolved `ActivityInfo` before the app runs.
  - **QC2 must set `android:showWhenLocked="true"` in the manifest** as well as the runtime call. Spec §6.1 only mentions the runtime call.
- **Keyboard over the lock screen works.** Samsung Keyboard comes up, `adjustResize` lifts the sheet, and typing works.
  - The keyboard toolbar shows a **clipboard** button. QC4's lock-boundary note must check whether Samsung hides clipboard history while locked. Clipboard history would be a read path, though it's Samsung's UI, not Orbit's.
- **The tile on One UI 8:** `cmd statusbar add-tile` put it first in the compact round-button grid. Its label is hidden there and only the `ic_stat_orbit` mark shows; label and subtitle appear in the expanded or edit view.

## 2. Speech works while locked ✅

Over the lock screen, both engines got the mic (not silenced) and returned text:
- Google default: "CS 203 quiz tomorrow at 10" (conf 0.87).
- On-device: returned text, though that one utterance was garbled ("ch2 03^10 ch2co3^10").

## 3. Recognition services

| | |
|---|---|
| Installed `RecognitionService`s | `com.google.android.tts/…GoogleTTSRecognitionService` (Speech Services by Google), `com.google.android.as/…AiAiSpeechRecognitionService` (Android System Intelligence), `com.anthropic.claude/…ClaudeRecognitionService` (Claude app: listed, **not tested**; third-party cloud, not a candidate) |
| **System default** (`voice_recognition_service`) | **Google** (`GoogleTTSRecognitionService`). There's **no Samsung recognizer** on this phone, so `speechServiceComponent = null` (system default) is right. |
| `isOnDeviceRecognitionAvailable` | **true** (`createOnDeviceSpeechRecognizer` binds the ASI service) |
| On-device languages (`checkRecognitionSupport`) | **installed: `en-IN` only**. hi-IN, en-US, en-GB and 27 more are supported but not downloaded. Google reports no online list (and returns `ERROR 14 CANNOT_CHECK_SUPPORT` before the result). |
| Explicit ASI component from a third-party app | Accepted. It behaves the same as `createOnDeviceSpeechRecognizer`. |
| on-device + `hi-IN` | `ERROR 13 LANGUAGE_UNAVAILABLE` **before ready** (not installed) |

### Accuracy (my voice, unlocked, en-IN unless noted)

| Sentence | Google default (server) | On-device (ASI) |
|---|---|---|
| "CS203 quiz tomorrow at 10, revise the LUT slides before" | "CS 203 quiz tomorrow at 10 revise **look up table** slides before" (0.87) | "**cs203** quiz tomorrow at 10 **revised LED** slides before" (no confidence: always 0.0) |
| Hinglish "kal CS203 quiz hai at 10" | "**cal** CS 203 quiz **had** 10" (0.88) | "**cal** CS 2023 quiz at 10"; 3rd alternative "cal CS 2023 quiz **Hai** at 10" |
| Hinglish, **hi-IN** (Google) | "कल की 203 क्विज है अत 10" (Devanagari; `DumpParser` can't read it) | n/a (13 LANGUAGE_UNAVAILABLE) |
| `EXTRA_PREFER_OFFLINE` on Google default | similar quality to on-device ("it is good work is working good" for an ad-lib) | |

- Both engines catch the **date and time** in English, which is what `CalendarOffer` needs.
- Google keeps proper nouns and acronyms better; on-device misheard "LUT" and "revise".
- Neither handles "kal" ("cal") or keeps "hai". **hi-IN is a poor choice for Orbit:** Devanagari output breaks the English parser.
- **Recommendation:** default `speechLanguage = en-IN`, and keep Hindi as an option with a note that times may not be picked up.
- On-device alternatives sometimes end in stray `\` characters. Trim them.

### Behaviour that changes QC1 (`SpeechSource`)

**a. Engines probably end themselves earlier than 1.5 s (needs one more check).**
- Both engines finish **~0.3–0.5 s (Google) or ~0.65 s (on-device) after the last *partial callback***.
- Partials lag the audio, so the real trailing silence was longer than that. I didn't test a deliberate mid-sentence pause.
- So "a ~1 s mid-thought pause ends the session" is likely but not proven.
- **30-second check on "go":** say one sentence with a deliberate ~1 s pause in the middle, on both engines.
- **Proposed fix (needs your OK; it refines spec §5.3):** treat an engine `Final` as a *segment*. Restart listening straight away, append, and only finish when our own 1.5 s silence timer (no partial and low RMS) expires.
- Google re-ready takes ~150 ms, so the gap is small.

**b. RMS rate differs a lot.**
- Google: ~30 `onRmsChanged`/s, range −2…10 dB.
- On-device: **~2/s**, and one run sent a single RMS event.
- With on-device speech, the `ListeningMic` ring would jump in steps. The spring smoothing (QM2) helps, but the silence fallback **can't rely on RMS for on-device**; use "no new partial for 1.5 s" there.

**c. Nothing heard.** With silence or room noise, each engine ends on its own with `NO_MATCH`:
- Google default: after **1.9–5.5 s**.
- `EXTRA_PREFER_OFFLINE`: after ~8.4 s.
- On-device: after **~9 s**.
- Room noise alone triggers `onBeginningOfSpeech`, so it can't be used as "heard something".
- The spec's own 6 s "no partial → NO_MATCH" timer is needed for on-device and must stay.

**d. Spurious errors.**
- Re-creating the Google recognizer straight after destroying the last one gave `ERROR 11 SERVER_DISCONNECTED` *before* ready, followed by a normal `onReadyForSpeech`.
- Spec §5.3 would map that to NETWORK, which drops to typing for no reason. **Ignore errors that arrive before `onReadyForSpeech` when a ready follows within ~500 ms**, or only treat errors as fatal after ready.
- `SpeechRoute` already treats 12/13 as "server-side, try offline"; spec §5.3 maps them to CLIENT. For quick capture, 13 on-device with a non-installed language should fall back to the Google engine, not to typing.

**e. Readiness after `startListening`:**
- Google ~140–230 ms.
- On-device ~400 ms.
- Total tap → `onReadyForSpeech` over the tile: **~490 ms unlocked (warm)** and **~1.2 s locked** (see §4).

### On-device vs online: your call
- The existing in-app hold-to-talk (`SpeechRoute`) deliberately goes **Google server first** because it is more accurate. Spec §4 sets `preferOnDeviceSpeech = true`.
- The spike agrees Google is somewhat more accurate on names and acronyms. On-device is fully offline (en-IN is installed) and slower to start and to end.
- **Recommendation:** `preferOnDeviceSpeech = false` by default for quick capture (Google default service), with on-device as the automatic fallback when offline. That matches today's hold-to-talk.
- Flagged as your decision. The setting exists either way.

## 4. Timing (dev build = debuggable, like today's real app)

| Path | Tap → `onCreate` | Tap → first draw | Tap → focus | Tap → `onReadyForSpeech` |
|---|---|---|---|---|
| **Tile, unlocked, first tap in a process the panel started 18 s earlier** (1 run) | 201 ms | **679 ms** ❌ | 768 ms | 1306 ms |
| Tile, unlocked, repeat taps right after a previous capture (median of 6) | 80–94 ms | **189 ms** ✅ | 259 ms | **490 ms** |
| Tile, unlocked, process killed just before the panel opened (median of 5) | ~140 ms | ~645 ms | — | ~1090 ms |
| **Tile, locked** (1 run) | 105 ms | **248 ms** ✅ | **999 ms** ⚠️ | 1220 ms |
| Explicit launch, cold (widget-like; `am start -W`, median of 5) | process start → `onCreate` ~420 ms | onCreate → draw ~485 ms; **TotalTime ~1050 ms** ❌ | | ~810–950 ms after onCreate |
| Explicit launch, warm (median of 3) | | TotalTime ~158 ms | | |

- **Opening Quick Settings starts Orbit's process, but not the UI.** The panel binds the tile service, so the process exists before the tap, and Orbit's `Application.onCreate` (container + `AppStartup`) costs only ~20 ms.
  - The capture activity's classes and Compose are still cold, though. The first tap took **~650–680 ms** to first draw, whether the process was 0.4 s or 18 s old.
  - The 189 ms runs only happen when the sheet was drawn in that same process moments before.
  - In daily use the process gets reclaimed between captures. So **a typical tile tap on today's debuggable install is ~650 ms**, and that includes the locked case: the one locked run (248 ms) followed several captures in the same process.
- **Over the lock screen, window focus arrives ~750 ms late** (QS collapse over keyguard). If the recognizer waits for focus as §6.1 says, listening starts ~1 s after the tap.
  - **QC2 should start the recognizer in `onResume`/`onStart`, not on focus.** The mic works without focus.
- **Cold start is the problem, and it's about the build type, not the architecture.** I built the same spike **non-debuggable** (`-PqcNonDebuggable`, spike-only flag):

| Build | Cold TotalTime | Warm TotalTime |
|---|---|---|
| debuggable (today's real app is installed from `assembleDebug`) | ~1050 ms | ~158 ms |
| non-debuggable, default dexopt | **~330 ms** | — |
| non-debuggable + full AOT (`cmd package compile -m speed`, ≈ what a baseline profile buys) | **~300 ms** | **~80 ms** |

- **To get near 300 ms on a typical first tap, from the widget *or* the tile**, the real app needs to be installed as a non-debuggable build (e.g. the existing `release` type signed with the debug key so `install -r` keeps the data), ideally with a baseline profile.
- That changes how the real app is built and installed, so it's **your decision**. With today's debuggable install, the widget's cold path will be ~1 s.
- With today's debuggable install, only a repeat capture in a still-warm process meets 300 ms; the usual first tap from the tile or widget doesn't.
- I didn't measure the tile under a non-debuggable build. It's **expected to be ≤ ~330 ms**, because the cold `am start` (a dead process) bounds it from above. Verify in QC5.

## 5. Not tested in QC0 (on purpose)

- **Before first unlock (row 5):** not tested. It needs a reboot, wireless adb doesn't survive one, and it's your daily phone.
  - Expected: Orbit isn't direct-boot aware, so SystemUI can't bind the tile service before the first unlock. The tile is likely inert or shows "unlock to use", and `unlockAndRun` never runs.
  - Do not make the tile service `directBootAware`: that would start the process, and `OrbitApp.onCreate` → `AppStartup` would touch credential-encrypted DataStore/Room and crash. Check with you in QC4.
- Airplane mode (row 6): turning off the radios would drop wireless adb. On-device `en-IN` is installed, so offline speech should work. Check in QC5.
- The Claude app's recognition service was not given any audio.

## 6. Decisions for you before QC1

1. **Online vs on-device default.** Recommendation: Google default service first, on-device as the offline fallback (`preferOnDeviceSpeech = false`).
2. **Segment-and-append listening** to make "pause ≈ 1.5 s saves" real (§3a).
3. **Install the real app as a non-debuggable build** (§4) if you want a typical first tap at ~300–330 ms, for both the tile and the widget. Otherwise accept ~650 ms from the tile and ~1 s from a cold widget.

## 7. Carry into QC1–QC4 regardless

- Manifest `android:showWhenLocked="true"` (§1).
- Start the recognizer on resume, not focus (§4).
- Ignore pre-ready errors that recover (§3d).
- The on-device RMS rate is too low to use for silence (§3b).
- Keep the 6 s no-partial rule (§3c).
- Trim stray `\` from alternatives.
- Default language en-IN.
- Check the clipboard on the lock-screen keyboard (§1).

---

## 8. Learned along the way (device and tooling)

These aren't quick-capture design results, but they will save time in QC1–QC5.

**Build and adb on this PC**
- Neither `adb` nor `java` is on PATH in Claude's shells.
  - Gradle needs `JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"`.
  - adb lives at `%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe`.
- `./gradlew … -q` hides the "JAVA_HOME is not set" failure. The first spike build "succeeded" silently and a stale APK went onto the phone. Check the APK timestamp or drop `-q` when a build matters.
- `pm` commands need `--user 0`; without it they fail on the Secure Folder profile (user 150).
- `am start` can't open an `exported=false` activity. The spike used an exported `activity-alias` only for adb sweeps; the real activity stays non-exported.
- Debug-build logs can be read back with `adb shell run-as com.gurnoor.orbit.dev cat files/…`. That stops working when the build is non-debuggable; use logcat then.

**Driving the M33 from adb**
- Wireless debugging works for everything except locking and unlocking:
  - `input keyevent 223` (sleep) is ignored.
  - The power key event doesn't lock either.
  - The secure lock only engages 5 s after the screen goes off (`lock_screen_lock_after_timeout=5000`).
  - So locked tests need you to lock the phone by hand, and to unlock it with your PIN afterwards.
- Once the phone is locked, adb **can** wake it (`keyevent 224`), open Quick Settings (`cmd statusbar expand-settings`) and tap tiles with `input tap`. That's a real tap through the input pipeline, unlike `cmd statusbar click-tile`.
- Check the state with `dumpsys window | grep isKeyguardShowing` and `dumpsys trust` (`deviceLocked=1`).
- A black screenshot over the lock screen means the PIN bouncer is up, because that window is screenshot-protected. Confirm with logcat `handlePrimaryBouncerVisibilityChanged true`.
- `cmd statusbar add-tile` / `remove-tile` add and remove a tile without the edit UI. On One UI 8 a new tile lands first in the compact round-button grid, label hidden.
- The PC's TTS voice (en-US only) doesn't reach the phone's mic, so speech tests need a real voice. A large "Say: …" prompt on the sheet plus a scripted engine sweep made that a one-minute job. The sheet starts listening the moment it opens, so say that up front.

**The phone itself**
- There's no Samsung speech recognizer. The default is Speech Services by Google, and the Claude app also registers a `RecognitionService`, so any engine picker will list it.
- The real app is installed from a **debuggable** build (`assembleDebug`). That alone roughly triples cold start (§4).
- `OrbitApp.onCreate` runs `AppStartup` (rollover, nudge reschedule, widget refresh) whenever the process starts, including when Quick Settings binds a tile service. It's cheap (~20 ms), but it means the tile will run startup work every time the panel opens with Orbit's process dead.
