# Quick capture — milestone report (QC1–QC5)

Built 2026-11-09 on Samsung M33 (One UI 8, Android 16), all on-device checks in **Orbit dev** (`com.gurnoor.orbit.dev`). The real app was not touched until the v2.0 install.

## Decisions taken on "go" (the three open questions from the QC0 note)
1. **Google's speech service first, on-device as the offline fallback** (`preferOnDeviceSpeech = false`, a switch in Settings → Quick capture). Same routing as today's hold-to-talk.
2. **Segment-and-append listening.** An engine final is a segment; listening restarts and the thought ends only after 1.5 s with no new words (6 s with none → "Didn't catch that one").
3. **The real app stays a debuggable build** (`assembleDebug`, `install -r`), as before. Switching it to a non-debuggable build would roughly halve cold start (QC0: ~1050 ms → ~330 ms), but it changes how the daily app is built, so it's left as a follow-up for you to OK.

## Other calls made (calmest option)
- Locked capture **without** an Orbit calendar shows no `LaterNote` (the app couldn't ask later either), so nothing is promised that can't happen.
- The inbox meta shows the surface ("from widget", "from Quick Settings", "from shortcut"); in-app voice dumps show "voice".
- "Closes on its own" hides after the first touch on Saved, since the sheet then stays open.
- QM4 (mic disc morphing into the check) is a crossfade, not a shared-element morph.
- The widget title is drawn as a bitmap in Fraunces (launchers can't load bundled fonts), with the system serif as fallback. The picker preview layout uses the system serif.
- The onboarding explainer is one sheet with two steps: Allow mic, then (Android 13+) "Add Dump to Quick Settings", plus "Not now". Both flags are set on any answer.
- Static shortcuts need a literal package, so Orbit dev has its own `src/dev/res/xml/shortcuts.xml`.

## Tests
- JVM: `CaptureMachineTest`, `CalendarOfferTest`, `ListenRulesTest` (incl. `Transcript`). All pass with the rest of the suite.
- Migration: `MigrationTest.v3ToV4KeepsDumpsAsInAppTypedNotPending`.
- Compose: `CaptureUiTest` (run with `am instrument` on Orbit dev: **9/9 pass** together with `MigrationTest`) (sample → Saved + "Just now · voice"; Type instead keeps words, Save saves once; nothing heard; dismiss mid-sentence saves; locked → LaterNote + write-only line, no chip; chip added/undo).
- **Real upgrade on Orbit dev:** v3 build (`e1ad4db`) installed and seeded, then `install -r` with the new build. Schema went 3 → 4, all 7 dumps were kept, and old rows read `APP / typed / not pending`.

## Bug pass (M33)
| # | Scenario | Result |
|---|---|---|
| 1 | Widget tap from home | Not run on the home screen before sealing (you asked to seal). Same intent as the debug/tile path, which is verified. |
| 2 | "Aa" on the widget | Not run on the home screen; TYPE mode verified via the debug entry. |
| 3 | Locked, tile tap | Verified in QC0 (same manifest flags and tile code path); not re-run by hand before sealing. |
| 4 | Locked: route to anything else | Structural: the sheet has no link, button or intent into MainActivity; `CaptureContainer` has no read accessors. Not re-run locked by hand. |
| 5 | Reboot, tile before first unlock | Not run (needs a reboot; wireless adb doesn't survive it). Expected: the tile is inert until first unlock, since nothing is direct-boot aware; `unlockAndRun` is the safety net. |
| 6 | Airplane mode, voice | Not run (would drop wireless adb). Code path: offline → on-device `en-IN`, else typing "Voice isn't available right now". |
| 7 | Say nothing for 6 s | ✅ Tile tap, silence → "Type it instead? / Didn't catch that one." with the keyboard up. |
| 8 | Swipe away mid-sentence | ✅ by machine + Compose test (one save). |
| 9 | Double Enter / Final then dismiss | ✅ Device: typed + Enter twice → exactly one row (`via=TILE`, typed). Also unit-tested. |
| 10 | Mic revoked, unlocked | Unit + UI path: Typing "Type it for now" + "Allow mic"; granting switches to listening. |
| 11 | Mic revoked, locked | Unit-tested (`Blocked(MIC_NEEDS_SETUP_LOCKED)`); not run locked by hand. |
| 12 | Hinglish | From QC0: both engines hear "kal" as "cal" and drop "hai"; times are kept. Default stays en-IN. |
| 13 | Unlocked, time in thought | ✅ Fake calendar: chip "Looks like a time · Tue 10 Nov · 10:00" → "On your calendar · Tue 10:00 · Undo". Sheet Undo removed both the thought and its event. |
| 14 | Locked, time in thought | ✅ ("as if locked"): LaterNote shown; next open of the Dump tab showed C1 once; after "Not now" it didn't return. An older pending item shows "Looks like a time · Add?". |
| 15 | Font scale 1.3 | Sheet scrolls (verticalScroll); widget text is single-line with maxLines = 1. |
| 16 | Animations off | Compose follows the system animator scale; auto-close is a coroutine delay, so it still fires. |
| 17 | Rotate / kill mid-typing | Config changes are handled in place (no recreate); `onStop` saves whatever is there before the task finishes. |
| 18 | Visual audit | Q2, Q3, Q4 and Q6 match their frames (screenshots compared). One orange element only (Q4's Save). Fixed in review: the chip's dashed border was hidden under its fill, and the sheet's tap-blocker merged the whole sheet into one TalkBack button (caught by the Compose tests). |
| 19 | "Add Dump to Quick Settings" | ✅ The system "Add this button?" prompt appears and the tile lands in the panel. |

## Timing
Unchanged from QC0 for a debuggable install: a warm tile tap draws in ~190 ms, a typical first tap ~650 ms, and a cold widget ~1 s. See decision 3.

## Outside Orbit's control
- Samsung Keyboard shows its clipboard button over the lock screen.
- On One UI 8 the round Quick Settings tiles hide labels; the tile shows only the Orbit mark.
