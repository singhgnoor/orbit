# Orbit — Quick capture addendum (Claude Code brief, part 4)

This extends `docs/ORBIT_SPEC.md`, `docs/DAILY_LOG_SPEC.md` and `docs/CALENDAR_SPEC.md`; read them first. Their philosophy (ORBIT_SPEC §1) and design system (§4) still apply, and **§1 overrides this document** wherever they disagree. Where this document doesn't cover something, choose the calmest, simplest option and note it in your milestone report.

---

## 0. How to work

1. Save this file unchanged as `docs/QUICK_CAPTURE_SPEC.md`. Then apply the small edits to existing files listed in section 11.
2. **Start with the device spike (milestone QC0, section 10). It is the one milestone where you stop and wait for me.** It proves that on my Samsung M33 a Quick Settings tile can open a screen over the lock screen with the mic running. Report the results, then wait for my "go".
3. Write a half-page design note **before** coding each of these, in `docs/notes/`:
   - (a) the capture activity: task, window flags, show-when-locked, keyboard, and how it closes without landing in Orbit;
   - (b) speech: which recognizer, partial results, silence and errors, and the fallback to typing;
   - (c) the lock-screen boundary: what is reachable while locked, before first unlock, and the write-only guarantee.
4. Then show me a plan of 10 lines or fewer covering QC1–QC5 and wait for my "go". After that, work through them **without stopping**, except for:
   - a build error you can't resolve after three attempts;
   - a decision that would contradict ORBIT_SPEC §1.
5. Use the same loop after every screen: build → install → screenshot → compare with the Figma node → fix drift. Commit after each milestone.
6. **The bug pass in section 9 is mandatory.** A milestone isn't done until its tests pass and its section 9 rows are checked.

---

## 1. What this is

Brain dump without opening the app:
- **Home-screen widget (2×1):** one tap and Orbit is already listening. A small "Aa" opens the keyboard instead.
- **Quick Settings tile "Dump":** swipe down on the lock screen, tap, talk. The phone stays locked.
- **App shortcuts** (long-press the icon): "Dump a thought" and "Voice dump".

All three open the **same capture sheet**, a small bottom sheet over whatever you were looking at. When it closes you're back on the home screen or lock screen, never inside Orbit.

My phone is a **Samsung Galaxy M33 (One UI)**. One UI only allows system widgets on the lock screen, so the lock screen uses the Quick Settings tile. Don't build a lock-screen widget.

Design intent, in priority order. Treat any violation as a bug:
1. **One tap, then talk.** From tap to listening in about 300 ms. No splash, no intro, no app UI.
2. **Pausing saves.** About 1.5 s of silence saves the thought. There is no Save button in voice mode.
3. **A thought is never lost.** Dismissing the sheet with words in it (spoken or typed) saves them. Speech errors fall back to the keyboard with the words kept.
4. **Locked means write-only.** Over the lock screen the sheet can add a thought and show *that* thought, nothing else: no inbox, notes, plans, past dumps or calendar.
5. **No sorting at capture.** No tags, no counts, no "inbox: 6". Sorting happens in the Dump inbox and the evening plan.
6. **No new notifications, no foreground service, no new network calls by Orbit.**

---

## 2. Design source

Figma file `qnVdIo12tFyUCWLpYyPrJ4`, page **"Orbit — Quick capture"** (`53:469`). Use `get_screenshot` / `get_design_context` on these nodes. All text in them is sample data.

| # | Frame | Node ID |
|---|---|---|
| — | Spec board: principles, flow, widget anatomy, motion QM1–QM5, edge states | `57:892` |
| Q1 | Home screen — Dump widget (2×1) | `53:620` |
| Q2 | Listening (opens on tap) | `55:575` |
| Q3 | Saved — with calendar chip | `55:659` |
| Q4 | Type it instead (Aa, or nothing heard) | `55:750` |
| Q5 | Lock screen — Quick Settings tile | `56:802` |
| Q6 | Over the lock screen — saved, write-only | `56:937` |
| — | Components (widget `53:543`, quick tile `56:793`, icon/qc-*) | `53:470` |

The home screen, lock screen, Quick Settings panel and keyboard in these frames are **placeholders for system UI**; Android/One UI draws the real ones. Only the widget, the tile's label/icon and the capture sheet are Orbit's.

---

## 3. Design additions to `OrbitTheme`

No new colour tokens. New components (each with `@Preview`s):

- **`CaptureSheet`**: the shell shared by every state. White, top radius 28 (`radius/phone`), 24dp side padding, 12dp top, 32dp bottom (24dp when the keyboard is up), a 36×4 hairline handle, 20dp gap between children. A full-screen scrim of text/primary at 0.30 behind it. Drag down to dismiss (which saves, per §1.3).
- **`ListeningMic`**: 144dp. An accent/powder-wash halo (144), a 1.5dp accent/powder ring (112) and an accent/powder disc (80) with a 32dp mic icon in text/on-powder. The ring's scale follows the input level (0.96 → 1.06 from `onRmsChanged`, smoothed). **No idle loop**: with no sound it rests at 1.0.
- **`LiveTranscript`**: Body/lg, centred, text/primary. The most recent partial words (those that changed since the last stable result) are text/muted.
- **`CalendarChip`**: white, 1dp dashed accent/powder border (dash 4, gap 3; the "suggestion" style from CALENDAR_SPEC), radius md 12, padding 12/16. It holds a 10dp colour dot (the `ColourPicker` colour), "Looks like a time" (Label, text/primary) over the mono date/time (text/secondary), and a "+ Add to calendar" pill (powder-wash, Label, text/powder). After adding, it becomes "On your calendar · Undo".
- **`LaterNote`** (locked only): a powder-wash card, radius 14, with the calendar icon (text/powder), "Looks like a time · Tue 10:00" (Label) and "Orbit will ask about your calendar when you're in." (Caption, secondary).
- **`DumpWidget`** (Glance, section 6.5) and the **tile icon**: the monochrome mark (`ic_stat_orbit`).
- New icons from the Figma components (24dp, 1.75 stroke): mic, keyboard, undo, calendar, lock, check. Reuse any that already exist.

Screen rules still hold: at most one orange element per screen (only Q4's "Save to dump"), and Q2's mic disc is that screen's one powder block.

---

## 4. Data model (Room migration; do not drop existing data)

- `DumpItem` += `capturedVia` [APP | WIDGET | TILE | SHORTCUT] (default APP for existing rows), `byVoice: Boolean = false`, `calendarOfferPending: Boolean = false`.
- No other tables. Quick capture writes through the existing `DumpRepository`, so dump items made here are identical to in-app ones (they feed Plan candidates and the C1 flow as usual).
- **Settings (DataStore):**
  - `speechLanguage = "en-IN"` (options: English (India), English (US), Hindi, Device default);
  - `preferOnDeviceSpeech = true`;
  - `speechServiceComponent: String?` (null = system default; set from the QC0 findings if Samsung's default is poor);
  - `quickCaptureExplained: Boolean`;
  - `tileAddPromptShown: Boolean`.
- The meta line in the inbox for these items reads "Just now · voice" / "14:02 · from widget" etc. (reuse the existing meta style).

---

## 5. Logic (pure Kotlin in `domain/` where marked, all unit tested)

### 5.1 `CaptureMachine` (domain, pure)
A small state machine the sheet renders from. No Android types.

- **States:** `Listening(partial)`, `Typing(text, reason)` where reason ∈ {USER_CHOSE, NOTHING_HEARD, SPEECH_UNAVAILABLE, NO_MIC_PERMISSION}, `Saved(itemId, text, calendar: CalendarOffer)`, `Blocked(reason)` where reason ∈ {NOT_UNLOCKED_SINCE_BOOT, MIC_NEEDS_SETUP_LOCKED}, `Closed`.
- **Start:** mode VOICE → `Listening("")` (or `Typing(NO_MIC_PERMISSION)` when unlocked without the permission, or `Blocked(MIC_NEEDS_SETUP_LOCKED)` when locked without it); mode TYPE → `Typing("", USER_CHOSE)`. Not unlocked since boot → `Blocked(NOT_UNLOCKED_SINCE_BOOT)`.
- **Events and transitions:**
  - `Partial(text)` → update `Listening`.
  - `Final(text)` with non-blank text → save → `Saved`.
  - `Final("")`, `NoMatch`, `SpeechTimeout` → `Typing(NOTHING_HEARD)`, keeping any partial text in the field.
  - `SpeechError(network | client | busy | unavailable)` → `Typing(SPEECH_UNAVAILABLE)`, keeping partial text.
  - `UserTapsTypeInstead` / `UserTapsTranscript` → stop listening → `Typing(USER_CHOSE)` with the partial text.
  - `UserTapsMic` (in Typing) → `Listening` (the typed text stays and new speech is appended after a space).
  - `Enter` / `SaveTapped` with non-blank text → save → `Saved`.
  - `Dismiss` (drag down, back, tap the scrim, activity stopped): non-blank text or partial → save → `Closed`; blank → `Closed`.
  - `Undo` (in Saved) → delete the item (and its calendar event, if one was added from the chip) → `Closed`.
  - `AutoCloseElapsed` (1800 ms after entering Saved, only if there was no touch in Saved) → `Closed`. Any touch on the sheet cancels the timer for good.
- **Exactly one save per session:** a session id guards the repository call. Double events (Final then Dismiss, double Enter) never create two items.

### 5.2 `CalendarOffer` (domain, pure)
Given the saved text, `now`, `DayClock`, `isLocked`, calendar permission and `orbitCalendarId`:
- Run the existing `DumpParser`. If null → `None`.
- If **locked** → `Later(parsed)` (show `LaterNote`, set `calendarOfferPending = true`, store `parsedJson`).
- If unlocked but no permission or no Orbit calendar → `None` (exactly like CALENDAR_SPEC 6.2).
- If DEADLINE → `None` here (deadlines go through the normal C1 "Make it a task?" flow in the app, so set `calendarOfferPending = true`).
- Otherwise → `Chip(parsed, colorKey)`.

### 5.3 `SpeechSource` (data layer, interface + Android implementation + fake)
- Interface: `start(languageTag)`, `stop()`, `cancel()`, and a `Flow<SpeechEvent>` of `Ready`, `Rms(db)`, `Partial(text)`, `Final(text)`, `Error(kind)`.
- **Android implementation** wraps `SpeechRecognizer` on the main thread:
  - If `preferOnDeviceSpeech` and `SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx)` (API 31+) → `createOnDeviceSpeechRecognizer`. Otherwise `createSpeechRecognizer(ctx, speechServiceComponent?)`.
  - Intent: `ACTION_RECOGNIZE_SPEECH`, `LANGUAGE_MODEL_FREE_FORM`, `EXTRA_LANGUAGE` = `speechLanguage`, `EXTRA_PARTIAL_RESULTS = true`, `EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS = 1500`, `EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS = 1500` (hints; many engines ignore them, which is fine).
  - **Own silence fallback:** if the engine keeps listening, finish after 1500 ms with no new partial *and* RMS below the noise floor, by calling `stopListening()` (which yields `Final`).
  - **Nothing heard:** no partial within 6 s of `Ready` → `Error(NO_MATCH)`.
  - Map `ERROR_NO_MATCH`/`ERROR_SPEECH_TIMEOUT` → NO_MATCH; `ERROR_NETWORK*`/`ERROR_SERVER*` → NETWORK; `ERROR_RECOGNIZER_BUSY` → BUSY; `ERROR_INSUFFICIENT_PERMISSIONS` → PERMISSION; anything else → CLIENT.
  - Always `destroy()` the recognizer when the sheet closes. **No audio is ever stored.**
- **`FakeSpeechSource`** (debug + tests): replays a scripted list of events with delays. Debug can pick "Sample sentence", "Nothing heard" or "Network error".

### 5.4 `LockState` (data layer, thin)
- `isLocked = KeyguardManager.isKeyguardLocked`, re-read on every resume.
- `unlockedSinceBoot = UserManager.isUserUnlocked`. Room lives in credential-encrypted storage, which is available while locked **after** the first unlock. Before that, never touch Room: show `Blocked(NOT_UNLOCKED_SINCE_BOOT)`. Don't add direct-boot support.

---

## 6. Screens and behaviour

### 6.1 `QuickCaptureActivity` (the only entry point for all three surfaces)
- A **separate, minimal activity**, not `MainActivity`, so it doesn't pay for the splash, intro, nav graph or start-route logic.
- Manifest:
  - `android:taskAffinity=""`, `android:excludeFromRecents="true"`, `android:launchMode="singleTask"`, `android:noHistory="false"`, `android:exported="false"` (shortcuts, tile and widget all use explicit intents);
  - theme `Theme.Orbit.Capture`: translucent window, transparent background, no window animation (the sheet animates itself), no splash;
  - `android:windowSoftInputMode="adjustResize|stateHidden"`.
- In `onCreate`, call `setShowWhenLocked(true)`. **Do not** call `setTurnScreenOn` and **do not** request keyguard dismissal: the phone stays locked.
- Extras: `mode` = VOICE | TYPE, `via` = WIDGET | TILE | SHORTCUT. A new intent while open (`onNewIntent`) is ignored if a session is in progress.
- **Write-only guarantee:** this activity only depends on `DumpRepository.add/delete`, `CalendarOffer`, `CalendarWriter` (unlocked only) and settings. It must not read the inbox, notes, plans or any other dumps. Enforce it by giving it a narrow `CaptureContainer` with only those dependencies.
- When the state reaches `Closed`, play the exit animation and call `finishAndRemoveTask()`, which returns you to the home or lock screen.
- **Performance:** first frame of the sheet within 300 ms of the tap on the M33 (measure in QC0 and QC5). Start the recognizer as soon as the window has focus; don't wait for the sheet animation.

### 6.2 Q2 · Listening (`55:575`)
- Header row: "LISTENING" (Label/caps, text/secondary) on the left; "Type instead" with a keyboard icon (Label, text/secondary) on the right.
- `ListeningMic`, then `LiveTranscript` (empty at first: show nothing, not a placeholder), then the Caption "Pause and it saves itself. Keep talking and it keeps listening." (text/muted).
- Tapping the transcript → typing with that text. Tapping the mic disc → stop listening and save what's there (the explicit "I'm done" for people who want it).
- Haptic: none on open (keep it quiet), `CONFIRM` on save.

### 6.3 Q3 · Saved (`55:659`)
- Header: a 44dp powder-wash circle with a text/powder check; "SAVED TO YOUR DUMP" (Label/caps) over "Out of your head." (Title/md).
- The saved thought in a bg/base card, radius 16: text in Body/strong, meta "Just now · voice" or "Just now · typed".
- `CalendarChip` when `CalendarOffer` is `Chip`. Tapping "+ Add to calendar" writes the event straight away (CALENDAR_SPEC 5.6: Orbit calendar only, colour key, sync, `OrbitEvent` row), sets `DumpItem.calendarEventId` and marks it triaged. The chip then reads "On your calendar · Tue 10:00 · Undo"; Undo there removes only the event. **Adding counts as a touch, so the sheet no longer auto-closes.** There is no edit in the sheet; edits happen from the inbox (C2).
- Footer: "Undo" (undo icon, Label, text/primary) on the left removes the thought (and the event if added); "Closes on its own" (Caption, text/muted) on the right. Never show a countdown or seconds.

### 6.4 Q4 · Type it instead (`55:750`)
- Title (Title/md) and subtitle (Caption, secondary) by reason:
  - USER_CHOSE: "Type it" / "It goes to the same place as your voice dumps."
  - NOTHING_HEARD: "Type it instead?" / "Didn't catch that one. It goes to the same place."
  - SPEECH_UNAVAILABLE: "Type it instead?" / "Voice isn't available right now. It goes to the same place."
  - NO_MIC_PERMISSION (unlocked): "Type it for now" / "Orbit needs the mic to listen." plus a text/powder "Allow mic" link that requests `RECORD_AUDIO` from this activity.
- A 48dp powder-wash mic button on the right of the header switches back to listening (hidden for NO_MIC_PERMISSION until it's granted).
- The input: card-raised, radius md, 1dp accent/powder border while focused, Body/lg, multi-line, autofocus with the keyboard shown. Enter saves (`imeAction = Done`); Shift+Enter isn't needed.
- Caption: "Enter saves. Swipe it away and it still saves." Then the orange **Save to dump** (`OrbitButton` Primary, full width), disabled while blank.

### 6.5 Q1 · `DumpWidget` (Glance, `53:620`, component `53:543`)
- `appwidget-provider`: `targetCellWidth=2`, `targetCellHeight=1`, `minWidth=180dp`, `minHeight=56dp`, `resizeMode="horizontal"`, `widgetCategory="home_screen"`, `updatePeriodMillis=0` (it has **no data**, so it never refreshes), a `previewLayout` (Android 12+) and a `previewImage` exported from the Figma component.
- Layout: white, radius 20 (use the system's `system_app_widget_background_radius` clipping when available), padding 12, row with a 40dp accent/powder disc + text/on-powder mic, then a column: "Dump a thought" (Fraunces 17, text/primary) over a row "Tap to talk" (Caption, text/muted) … "Aa" pill (card-raised, Label, text/secondary).
- Clicks: the whole widget → `actionStartActivity(QuickCaptureActivity, mode=VOICE, via=WIDGET)`; the "Aa" pill (its own clickable with at least a 48dp hit area) → `mode=TYPE`. Use explicit intents with `FLAG_ACTIVITY_NEW_TASK`.
- Wider than 2 cells: keep the same content left-aligned; never add counts or the last thought.
- Glance can't use the bundled fonts in every launcher. If Fraunces doesn't render on One UI, fall back to the system serif and note it in the report.

### 6.6 Q5 · `DumpTileService` (`56:802`)
- Manifest: `android.permission.BIND_QUICK_SETTINGS_TILE`, intent filter `android.service.quicksettings.action.QS_TILE`, label "Dump", icon `@drawable/ic_stat_orbit`, meta-data `android.service.quicksettings.TOGGLEABLE_TILE=false`. Keep the tile at `STATE_INACTIVE` (it's a launcher, not a switch); subtitle "Talk it out" on API 29+ where supported.
- `onClick()`:
  - If not unlocked since boot → `unlockAndRun { open capture }` (the system asks for the PIN once; after that it opens the sheet).
  - Otherwise → **don't** call `unlockAndRun`. Open the capture activity directly: on API 34+ `startActivityAndCollapse(PendingIntent)` (immutable, explicit), below that `startActivityAndCollapse(Intent)` with `FLAG_ACTIVITY_NEW_TASK`. The activity's show-when-locked flag puts it over the lock screen.
- **Add the tile for me:** Settings → Quick capture has "Add Dump to Quick Settings", which calls `StatusBarManager.requestAddTileService(...)` (API 33+). On older versions it shows "Swipe down twice, tap the pencil, and drag Dump in." Show the button once on first run of this feature too (after the mic explainer), then never again unless I open Settings.

### 6.7 Q6 · Over the lock screen (`56:937`)
Same states as Q2–Q4, with these differences while `isLocked`:
- The Saved kicker reads "SAVED · PHONE STAYS LOCKED".
- Instead of the chip: `LaterNote` when `CalendarOffer` is `Later`; nothing otherwise.
- One extra line above the footer: a 16dp lock icon + "Only adds here. Nothing in Orbit can be read from the lock screen." (Caption, text/muted).
- `Blocked` states render as a small sheet with one sentence and a calm "OK":
  - NOT_UNLOCKED_SINCE_BOOT (tile path handles this with `unlockAndRun`; the widget can't be reached while locked, so this is a safety net): "Unlock once to start using Dump."
  - MIC_NEEDS_SETUP_LOCKED: "Unlock once to set up the mic. You can type for now." plus a "Type instead" button (typing works while locked).

### 6.8 Pending calendar offers (in the app)
- Items with `calendarOfferPending = true` show the existing C1 sheet **the next time I open the Dump tab**, for the newest such item only. Answering it (Add / Edit / Not now) clears the flag. Older pending items show a small "Looks like a time · Add?" text/powder action in their inbox meta instead of another sheet.
- Never surface pending offers anywhere else (no Today line, no notification).

### 6.9 App shortcuts and Settings
- `res/xml/shortcuts.xml` (static): "Dump a thought" (`mode=TYPE`) and "Voice dump" (`mode=VOICE`), both with `via=SHORTCUT`, icons from the icon set on a paper background.
- **Settings → "Quick capture"** (same visual language as the other Settings sections):
  - "Add Dump to Quick Settings" (6.6);
  - mic status: "Mic: allowed" or "Mic: off — Allow" (requests the permission);
  - "Speech language" (the options in section 4);
  - "Use on-device speech when available" (an `OrbitSwitch`);
  - "Speech engine" row showing which service is used, with a picker listing the installed `RecognitionService`s (from QC0).
- **Onboarding:** the first time I open the Dump tab after this update, show one calm explainer screen: "Dump from anywhere. Add the widget, or the Dump tile in Quick Settings — one tap and Orbit listens. Locked phones stay locked." with **Allow mic** (requests `RECORD_AUDIO`) and **Not now**. Never nag again.
- **Debug section:** "Open capture · voice", "Open capture · type", "Fake speech: sample / nothing heard / network error" (switches `SpeechSource` to the fake), and "Open capture as if locked" (forces the locked rendering so screenshots don't need a real lock screen).

---

## 7. Motion (Compose). Match the spec board `57:892`
If `ANIMATOR_DURATION_SCALE == 0`, everything snaps.

| ID | What | How |
|---|---|---|
| QM1 | Sheet in/out | Slide up from below 280 ms `FastOutSlowInEasing`; scrim 0 → 0.3 over 200 ms. Out: slide down 220 ms, scrim → 0, then `finishAndRemoveTask()`. Drag down past 25% of the sheet height to dismiss. |
| QM2 | Listening ring | Ring scale follows smoothed RMS (0.96 → 1.06, `animateFloatAsState(spring(stiffness = StiffnessLow))`). No sound → rests at 1.0. Stops the moment listening ends. **No infinite or idle animation.** |
| QM3 | Words | New words fade in over 120 ms. A changed partial crossfades; no jumping layout (the transcript grows downward and the sheet grows with `animateContentSize`). |
| QM4 | Saved | The mic disc shrinks into the 44dp check circle (shared element, 240 ms) while the check path draws 0 → 1; haptic `CONFIRM` (API 30+, else `CONTEXT_CLICK`). |
| QM5 | Auto-close | After 1800 ms with no touch in Saved, run QM1-out. Any touch cancels it. |

---

## 8. Seed and debug data
- No seed data is needed. For screenshot comparisons use the fake speech source with the sample sentence "CS203 quiz tomorrow at 10 — revise the LUT slides before", the fake calendar from CALENDAR_SPEC §8 (so Q3 shows the Banana chip for Tue 10:00), and "Open capture as if locked" for Q6.
- For Q4, type "Ask bhaiya about the approval chain for the reimbursement portal" with reason NOTHING_HEARD.

---

## 9. Testing and the bug pass (required)

**Unit tests (JVM):**
- **`CaptureMachine`:**
  - VOICE start with permission → Listening; without permission unlocked → Typing(NO_MIC_PERMISSION); without permission locked → Blocked(MIC_NEEDS_SETUP_LOCKED); not unlocked since boot → Blocked(NOT_UNLOCKED_SINCE_BOOT).
  - Partial then Final → exactly one save, Saved.
  - NoMatch with a partial → Typing(NOTHING_HEARD) with the partial kept.
  - Network error → Typing(SPEECH_UNAVAILABLE).
  - Dismiss with partial text → one save; dismiss blank → no save.
  - Final followed by Dismiss → still exactly one save.
  - Typing → mic → speech appends after the typed text.
  - Undo → delete called once, Closed.
  - AutoClose fires only with no touch; a touch cancels it.
- **`CalendarOffer`:** locked → Later; unlocked + permission + Orbit calendar → Chip with the right colour; no Orbit calendar → None; DEADLINE → None with pending set; no date or time → None.
- **Silence fallback** (with a fake clock): 1500 ms of no partial and low RMS → stop; continuous partials keep listening; no partial in 6 s → NO_MATCH.
- **Migration:** existing dump items get `capturedVia = APP`, `byVoice = false`, `calendarOfferPending = false`.

**Compose UI tests (with `FakeSpeechSource`):**
- The sample sentence → the transcript appears → Saved shows the text and "Just now · voice".
- "Type instead" → the keyboard state keeps the partial text; Enter saves.
- Nothing heard → Q4 title "Type it instead?".
- Dismiss mid-sentence → the item exists in the repository.
- Locked rendering → no chip, `LaterNote` shown, the write-only line shown.
- Chip "+ Add to calendar" with the fake calendar → "On your calendar"; Undo removes the event.

**Manual bug pass on the M33.** Check every row and record the results in the milestone report:

| # | Scenario | Expected |
|---|---|---|
| 1 | Widget tap from the home screen | Listening in ≤300 ms (measure); closing returns to the home screen, not Orbit |
| 2 | "Aa" on the widget | Typing with the keyboard up; Enter saves |
| 3 | Locked phone, tile tap | Sheet over the lock screen, no PIN asked, mic works; after save the phone is still locked |
| 4 | Locked: try to reach anything else | No route from the sheet to the inbox, notes, plans or the app |
| 5 | Reboot, don't unlock, tap the tile | The system asks to unlock once, then the sheet opens; no crash |
| 6 | Airplane mode, voice | On-device speech works, or it falls back to typing with "Voice isn't available right now"; nothing lost |
| 7 | Say nothing for 6 s | Typing with "Didn't catch that one" |
| 8 | Swipe the sheet away mid-sentence | The heard words are in the inbox |
| 9 | Double-tap Enter / Final then dismiss | One item |
| 10 | Mic permission revoked, unlocked | Typing with "Allow mic"; granting it switches back to voice |
| 11 | Mic permission revoked, locked | "Unlock once to set up the mic. You can type for now." |
| 12 | Hinglish sentence ("kal CS203 quiz hai at 10") | Note what each speech engine produced (default vs Google, on-device vs not) |
| 13 | Unlocked with a time in the thought | Chip shows; Add puts it on the Orbit calendar in the right colour; Undo removes it |
| 14 | Locked with a time in the thought | `LaterNote` shows; next open of the Dump tab shows C1 for it once |
| 15 | Font scale 1.3 | Sheet scrolls; nothing clipped; widget text truncates with an ellipsis, never overlaps |
| 16 | Animations off | Everything snaps; auto-close still works |
| 17 | Rotate / kill the process mid-typing | Text restored or saved; never lost |
| 18 | Visual audit of Q1–Q6 vs Figma | ≤1 orange, one powder block on Q2, no borders except focus and the dashed chip, no counts anywhere |
| 19 | "Add Dump to Quick Settings" in Settings | The system prompt appears and the tile lands in the panel |

---

## 10. Milestones (commit after each)

- **QC0 · Device spike (stop and report).** A throwaway branch `spike/quick-capture` with: a bare `QuickCaptureActivity` (translucent, `setShowWhenLocked(true)`, a plain text field and a live partial-transcript line) and a bare `DumpTileService` that opens it. On the M33, record:
  - does the tile open the activity **over the lock screen without asking for the PIN**, on the current One UI version? (Note the version.)
  - which `RecognitionService`s are installed (`packageManager.queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0)`), which one is the default, whether on-device recognition is available, and how each handles one English and one Hinglish sentence;
  - does speech work while locked;
  - time from tile tap to the first frame and to `onReadyForSpeech`.

  Write the findings to `docs/notes/quick-capture-spike.md`, then **stop and wait for my "go"**. If the lock-screen launch fails, propose the calmest alternative (for example the lock-screen shortcut slot launching the same activity) and wait.
- **QC1 · Data + domain:** the migration, DataStore keys, `CaptureMachine`, `CalendarOffer`, `SpeechSource` + fake, `LockState`, and their unit tests. **Done when** all tests pass.
- **QC2 · Capture sheet:** `QuickCaptureActivity` (proper), `CaptureSheet`, Q2/Q3/Q4 states, the calendar chip, app shortcuts, the debug entries, QM1–QM5. **Done when** the debug-launched sheet matches `55:575`, `55:659` and `55:750`.
- **QC3 · Widget:** `DumpWidget`, its preview, the two click targets. **Done when** Q1 matches `53:620` on the M33 home screen and rows 1–2 pass.
- **QC4 · Tile + lock screen:** `DumpTileService`, the locked rendering (Q6), `Blocked` states, pending calendar offers in the Dump tab, Settings → Quick capture, the onboarding explainer, `requestAddTileService`. **Done when** rows 3–5, 11 and 14 pass.
- **QC5 · Polish + bug pass:** everything in section 9, the 300 ms check, and final screenshots next to Figma.

---

## 11. Edits to existing files

- **`docs/ORBIT_SPEC.md`:**
  - §3 table: add the rows from section 2.
  - §5 Brain dump: add "Quick capture from the home screen widget, the Quick Settings tile and app shortcuts — see QUICK_CAPTURE_SPEC."
  - §5 Settings: add the "Quick capture" section.
  - §9 Network: add "The system speech service may use the network when on-device recognition isn't available; Orbit itself makes no new network calls."
  - §10 Never do: keep "no foreground services"; add "no lock-screen route to anything except adding a thought".
- **`docs/CALENDAR_SPEC.md` §6.2:** add "Dumps from quick capture use the in-sheet chip (QUICK_CAPTURE_SPEC 6.3) instead of C1; locked captures set `calendarOfferPending` and get C1 the next time the Dump tab opens (6.8)."
- **`CLAUDE.md`:** add one line under the spec lines: "Quick capture addendum: docs/QUICK_CAPTURE_SPEC.md (Q1–Q6). One tap, then talk; pausing saves; a thought is never lost; locked = write-only."
