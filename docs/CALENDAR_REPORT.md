# Calendar addendum: milestone report (CM1–CM5)

Built against `docs/CALENDAR_SPEC.md`. Everything was tested on the SM-M336B over wireless adb in **Orbit dev** (`com.gurnoor.orbit.dev`). The real app was only updated at the end, with `install -r`.

## What the device taught us
- **Reminders (§5.6, row 15).** Events written from the phone get **no** default notification from Google: after two sync rounds there were no Reminders rows and `hasAlarm=0`. So Orbit takes the fallback path and writes one alert: 10 min, or 30 for a timed exam. All-day markers and weekly classes get none (a calm choice). The copy says "reminder 10 min before", so it stays true.
- **Colour keys.** Google exposes keys 1–11, but stores Google's old pastel values in `Colors`. Orbit therefore draws its own cal- tokens for those keys, so it matches the Google Calendar app.
- **Sync requests.** Android ignores `requestSync` for accounts an app can't see. Uploads are carried by the calendar provider's own upload sync, which reliably ran within seconds to a few minutes.
- **Bulk deletes.** Removing 11 classes at once tripped Android's `too-many-deletions` guard. No prompt appeared, and the next sync had Google restore the events. Remove all and timetable Undo now go **two events at a time**, waiting for each pair to reach Google, through a persisted queue that resumes after a restart or offline period. The 11 test events from that incident were removed with a one-off shell sync (`requestsync --override-deletions`, on those rows only). No other calendar data was pending or touched.

## Choices where the spec was silent or the frame disagreed
- **Big 3 suggestion time in the C3 seed.** It lands at 12:30, not Figma's 17:00. The §5.5 first-fit rule finds 12:30–14:00 free, so I kept the rule.
- **Gap captions.** Plan shows gaps ≥ 45 min (as spec'd). Today shows only gaps ≥ 90 min, since its 26dp hours are tight. The open stretch before the first block (Plan) and after the last block is never captioned. Durations are floored to 15 min ("2 h 15 m"). Together this matches both frames.
- **"call home" is Lavender (personal).** That follows the spec board; the spec text would have made it a people call.
- **A block with a date but no time** ("deep work 90 min tomorrow") gets the first free slot that day. If nothing fits, it becomes an all-day marker.
- **All-day events use `EVENT_TIMEZONE = UTC`.** The provider requires it.
- **Dump inbox.** Items added to the calendar stay in the inbox with "On calendar · Tue 10:00" until their event has passed. If deleted in Google, they leave quietly.
- **Debug-only additions.**
  - "Pretend time of day" (07:42 / 20:04 / 16:18), so seeded screenshots match the frames.
  - "Use fake calendar".
  - One real test event with undo.
  - "Open Shape it, then add".

## §9 bug pass
| # | Scenario | Result |
|---|---|---|
| 1 | Permission denied | ✅ on device (calendar access revoked from Orbit dev only): no timeline on Today or Plan, a dated dump shows no sheet and no explainer, Settings shows the single line "Calendar is off. Turn it on →", no crash. Access re-granted afterwards |
| 2 | No Orbit calendar picked | ✅ `CalendarFlowTest.noOrbitCalendarMeansReadButNoWrites`: reading works, no offer, writes return nothing. C5 shows the "Create a calendar called Orbit…" hint |
| 3 | Airplane mode, Add from C1 | ✅ by construction and observation. Writes are local provider inserts; each real test event sat `dirty=1` before syncing, with no UI dependency on the network. Not toggled on the phone, because airplane mode would drop wireless adb |
| 4 | Event deleted in Google | ✅ on device: a real dump event was deleted outside Orbit; the ledger row was dropped, the inbox item left, and the event was never recreated. Also covered by `CalendarFlowTest` |
| 5 | Event moved in Google | ✅ `CalendarFlowTest` (fake move → reconcile → the task's time follows) and `DayPlannerTest` (the slot reads its time from the ledger event) |
| 6 | Double-tap Add | ✅ `CalendarFlowTest.doubleTapAddMakesOneEvent` (two concurrent adds → one event); the button also ignores taps while writing |
| 7 | 01:30 "today at 2" | ✅ `DumpParserTest`: same DayClock day, 14:00 |
| 8 | Time zone change | ✅ by design: times are stored as instants, `ACTION_TIMEZONE_CHANGED` re-reads, and dedupe uses event ids. The phone's zone was not changed |
| 9 | 20+ events | ✅ `TimelineLayoutTest` (max 2 lanes, "+n", 22dp minimum on visual spans) and `CalendarUiTest.twentyEventsStayReadable` |
| 10 | Font scale 1.3 | ✅ on device at 1.3, then restored to 1.0. Plan's timeline stays readable (titles ellipsize); C2, the tallest sheet, scrolls inside the 92% cap and every row wraps; C5/C6 are lists that wrap |
| 11 | Animations off | ✅ on device with all three animation scales at 0, then restored to 1.0. Plan was fully drawn 0.4 s after the tap; motion keys off `LocalAnimationsOn` and snaps |
| 12 | Contest fetch fails | ✅ `ContestFeedTest.bad json is null`; the repository keeps the old cache and shows nothing |
| 13 | Timetable add, then Remove all | ✅ on device, real Orbit calendar. 11 weekly Blueberry classes synced (RRULE until 30 Apr); Remove all then took them out two at a time, survived an app restart mid-way (the queue resumed), and the calendar ended empty with no `too-many-deletions`. The first attempt, before this design, tripped the guard (see above) |
| 14 | Visual audit | ✅ from the device screenshots. One powder hero at most per screen: C4 keeps Today's hero, C6's is the week grid, C1–C3 and C5 have none. At most one orange element per screen: C1/C2/C6 primary, C3 "Set tomorrow", C4 has no new orange. No red anywhere. Google colours appear only as 3dp bars, 8–10dp dots and 24dp swatches |
| 15 | Default reminder | ✅ verified on device (above) |

## Tests
- **Unit (JVM).** All green with `./gradlew testDebugUnitTest`. The new ones: DumpParser (39-row table + edge cases), FreeGapFinder (incl. two DST days), SlotSuggester, OverlapAdvisor, ColourPicker, ContestFeed, TimelineLayout, DayPlanner.
- **Instrumented.** Run against Orbit dev via `am instrument`, never connectedAndroidTest. `testBuildType = dev`, so the test APK targets `com.gurnoor.orbit.dev`.
  - `MigrationTest` (1→2, 2→3);
  - `CalendarProviderTest` (local test calendar: insert/read/update/delete, RRULE, colour key, all-day);
  - `CalendarFlowTest` (fake calendar);
  - `CalendarUiTest` (dashed → solid, "Use 16:00", 22 events).

  Coverage note: §9 lists "dump shows the sheet / Not now never again" and "Add → solid / Undo removes it" as Compose UI tests. They are covered at the flow level in `CalendarFlowTest` (same code paths, without driving the sheet's UI), plus the on-device checks in CM4.

  The whole instrumented suite passes: **20/20** on the phone. `SmokeTest` now expects `com.gurnoor.orbit.dev`.

## Screens vs Figma
- **C1 (`42:477`), C2 (`47:602`), C5 (`48:638`), C6 (`48:778`):** match, including the copy, the gentle note and "Use 16:00".
- **C3 (`42:525`) and C4 (`42:579`):** match, apart from the gap-caption and Big 3 suggestion choices listed above.

Screenshots stay in the gitignored `screenshots/` folder.

## Updating the real app
1. Backed up `orbit.db` (+wal/shm) and settings first, read-only via `run-as`.
2. Rehearsed the 2→3 migration on a copy inside Orbit dev: every table's row count was unchanged.
3. Installed with `adb install -r` (same signer, versionCode 1). The 20:00 nudge alarm was re-armed through `MY_PACKAGE_REPLACED`.
4. Did not open the app. On first open it migrates and shows the calendar explainer once.
