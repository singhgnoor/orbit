# Orbit — Calendar addendum (Claude Code brief, part 3)

This extends `docs/ORBIT_SPEC.md` and `docs/DAILY_LOG_SPEC.md`; read them first. Their philosophy (ORBIT_SPEC §1) and design system (§4) still apply, and **§1 overrides this document** wherever they disagree. Where this document doesn't cover something, choose the calmest, simplest option and note it in your milestone report.

---

## 0. How to work

1. Save this file unchanged as `docs/CALENDAR_SPEC.md`. Then apply the small edits to existing files listed in section 11.
2. Write a half-page design note **before** coding each of these, in `docs/notes/`:
   - (a) CalendarContract writes: Orbit calendar, colour keys, reminders, sync, and undo;
   - (b) the dump parser grammar and how ambiguity resolves;
   - (c) reading a day: Instances, all-day events, the 04:00 boundary, and free-gap math.
3. Show me a plan of 10 lines or fewer covering the milestones in section 10, then wait for my "go". After that, work through them **without stopping**, except for:
   - a build error you can't resolve after three attempts;
   - a decision that would contradict ORBIT_SPEC §1.
4. Use the same loop after every screen: build → install → screenshot → compare with the Figma node → fix drift. Commit after each milestone.
5. **The bug pass in section 9 is mandatory.** A milestone isn't done until its tests pass and its section 9 rows are checked.

---

## 1. What this is

Orbit becomes **day-aware** and can **put things on my Google Calendar**:
- **See my day while planning.** Plan tomorrow and Today show a calm timeline: busy blocks from my calendars, free gaps labelled.
- **Dump → calendar.** When a dump contains a date or time ("CS101 quiz tomorrow at 10", "deep work 90 min today at 2"), Orbit offers one small sheet: *Add to your calendar?*
- **Times for the Big 3.** Each planned item can get a suggested free slot, added with one tap.
- **Contests.** Upcoming Codeforces rounds are suggested (never added on their own).
- **Timetable setup** for future semesters: courses + weekly slots → recurring events.

Design intent, in priority order. Treat any violation as a bug:
1. **Never writes silently.** Every calendar write comes from a tap I made *(Orbit 3: or a drop on Shape your day, ORBIT_3_SPEC §5.3)*. The dump is always saved first, whatever happens with the calendar.
2. **Dashed means suggestion.** Nothing appears solid on the timeline until it's really on my calendar.
3. **A clash is a note, not a warning.** No red, no warning icons, no "conflict" wording. Offer a free alternative and say keeping both is fine.
4. **Colour is information, not decoration.** Google event colours appear only as a 3dp bar or a small dot, never as a fill. Tomato (red) is never used.
5. **No new Orbit notifications.** Events use the calendar's own reminder (section 5.6). Orbit's 2-per-evening rule is untouched.
6. **Undo really undoes.** Orbit stores every event ID it creates; undo deletes the event, edits update it in place, and there are never duplicates.

---

## 2. Design source

Figma file `qnVdIo12tFyUCWLpYyPrJ4`, page **"Orbit — Calendar"** (`42:476`). Use `get_screenshot` / `get_design_context` on these nodes. All text in them is sample data.

| # | Frame | Node ID |
|---|---|---|
| — | Spec board: principles, parser examples, colour key, flow | `49:659` |
| C1 | Dump → "Add to your calendar?" sheet | `42:477` |
| C2 | Edit before adding | `47:602` |
| C3 | Plan tomorrow — "Your day" (full scroll) | `42:525` |
| C4 | Today — "Your day" (full scroll) | `42:579` |
| C5 | Settings → Calendar (full scroll) | `48:638` |
| C6 | Set up my week, next semester (full scroll) | `48:778` |

C3–C6 are drawn at their full scroll length. In the app they scroll inside the normal 412×917 viewport; nav bar and sticky CTA stay fixed as on the existing screens.

---

## 3. Design additions to `OrbitTheme`

**New colour tokens** (`OrbitColors.calendar`). These match Google's event colours so Orbit agrees with the Google Calendar app. **Use only for 3dp bars and dots (8–14dp).**

| Token | Hex | Google name / colorKey |
|---|---|---|
| cal/lavender | `#7986CB` | Lavender · "1" |
| cal/sage | `#33B679` | Sage · "2" |
| cal/grape | `#8E24AA` | Grape · "3" |
| cal/banana | `#F6BF26` | Banana · "5" |
| cal/peacock | `#039BE5` | Peacock · "7" |
| cal/graphite | `#616161` | Graphite · "8" |
| cal/blueberry | `#3F51B5` | Blueberry · "9" |

(Flamingo 4, Tangerine 6, Basil 10 and Tomato 11 are never offered. Events from other apps that already use them are displayed with their own colour bar, since that's the user's data.)

**New components** (each with `@Preview`s):
- **`DayTimeline`**
  - Inputs: `startHour`, `endHour`, `hourHeight` (Plan: 08–23 at 32dp; Today: 07–23 at 26dp), a list of `TimelineItem`s, the free gaps, and an optional `now`.
  - Left column of 44dp with mono 11 hour labels (text/muted) every 2 hours. Hairline rows every hour (labelled rows full alpha, the others at 55%).
  - Items sit at x = 48dp, full remaining width, height = duration × hourHeight − 2dp, with 1dp vertical inset.
  - Free gaps ≥ 45 min get a muted Caption at the vertical centre ("1 h 30 m free").
  - `now` (Today only): a 1.5dp text/powder line with an 8dp dot at the left edge and a "now" label. Never orange.
- **`TimelineEvent`** has three styles:
  - **Busy:** card-raised fill, radius sm (8), 3dp colour bar, title in Label (text/primary, 1 line, ellipsis), start time in mono 11 (text/muted) on the right; a second line (Caption, secondary) only when height ≥ 40dp.
  - **Orbit:** the same, but with a powder-wash fill. Used for blocks Orbit created for the Big 3 ("1 · Draft project report", meta "Big 3 · via Orbit").
  - **Suggestion:** white fill, 1dp dashed accent/powder border (dash 4, gap 3), colour bar at 55% alpha, title in text/secondary, and a "+ Add" pill (powder-wash, Label 11, text/powder) instead of the time.
- **`AllDayStrip`** (not drawn in Figma; build it in the same language): a single row of small chips above the timeline for all-day events (card-raised pill, 8dp colour dot, Label 11). Hidden when there are none.
- **`CalendarSheet`**: a bottom sheet, white, top radius 28, 24dp side padding, a 36×4 hairline handle, and a 28% umber scrim (text/primary at 0.28–0.32). Used by C1 and C2. Never full-screen.
- **`EventPreviewCard`** (C1): a paper (bg/base) card, radius lg, 4dp colour bar, title (Body/strong 16), neutral kind tag, mono date/time line, and the Caption "Orbit calendar · Banana · your default reminder".
- **`ColourSwatchRow`** (C2): seven 24dp dots in 36dp touch frames; the selected one gets a 2dp text/powder ring. The caption below names the colour and why it was picked.
- **`OrbitSwitch`** (C5): 44×26; on = text/powder track; off = card-raised track; a white 20dp knob with a soft shadow.
- **`GentleNote`** (C2): a powder-wash card, radius 14, with Label text/primary + Caption secondary and a white pill action ("Use 16:00").

The screen hero rules still hold: one powder hero per screen (C6's week grid is that screen's hero) and at most one orange element (the primary button). C4 keeps the existing Today hero, so its timeline uses no orange.

---

## 4. Data model (Room migration; do not drop existing data)

- `Task` += `calendarEventId: Long?`, `scheduledStart: Instant?`, `scheduledEnd: Instant?`. A Big 3 item with a time has these set.
- `DumpItem` += `calendarEventId: Long?`, `parsedJson: String?` (the cached `ParsedDump`), `calendarOfferDismissedAt: Instant?`.
- New `OrbitEvent(id PK, calendarEventId: Long, calendarId: Long, title, start: Instant, end: Instant, allDay: Boolean, kind` [BLOCK | MARKER | CONTEST | CLASS]`, colorKey: String?, source` [DUMP | BIG3 | CONTEST | TIMETABLE]`, sourceRef: String?` (dump id, task id, `cf:<contestId>`, timetable course id)`, createdAt)`. This is Orbit's own ledger of what it wrote, which drives undo, updates and dedupe.
- New `ContestCache(contestId PK, name, startAt: Instant, durationSec: Int, divisions: Set<String>, dismissedAt: Instant?, fetchedAt)`.
- New `Semester(id, startDate, endDate)`, `Course(id, semesterId, code, name, room?)`, `CourseSlot(id, courseId, dayOfWeek, start: LocalTime, durationMin)`.
- **Settings (DataStore):**
  - `orbitCalendarId: Long?`;
  - `visibleCalendarIds: Set<Long>` (default: all synced calendars except holidays/birthdays);
  - `colourMap: Map<EventKind, String>` (the defaults in 5.3);
  - `suggestContests = true`;
  - `contestDivisions = {DIV2, DIV3, EDU}`;
  - `defaultBlockMinutes = 60`;
  - `fallbackReminderMinutes = 10` (only used per 5.6);
  - `calendarExplained: Boolean`.

---

## 5. Domain logic (pure Kotlin in `domain/`, all unit tested)

### 5.1 `DumpParser` (pure Kotlin, on-device, no network)
Do **not** use ML Kit Entity Extraction: its language model downloads on first use, which breaks the network rule. Write a small, readable rule-based parser instead.

`parse(text, now, dayClock): ParsedDump?` returns `null` when there's no date or time. Otherwise it returns `ParsedDump(title, kind, date, start: LocalTime?, durationMin: Int?, allDay, colorKind, confidence)`.

**Recognise (case-insensitive, English):**
- **Days:**
  - today, tonight, tomorrow, tmrw, day after tomorrow;
  - weekday names and short forms (mon…sun, "this fri", "next tue");
  - "on 14 nov", "14/11", "nov 14".
- **Times:**
  - "at 2", "at 2:30", "2pm", "14:00", "1430";
  - "morning" = 09:00, "afternoon" = 14:00, "evening" = 18:00, "night"/"tonight" = 21:00;
  - "noon", "midnight".
  - Ranges: "2-4", "2 to 4pm", "from 14:00 to 15:30".
- **Durations:** "90 min", "90m", "1.5h", "2 hours", "an hour", "half an hour".
- **Kind words:**
  - MARKER: quiz, test, exam, midsem, endsem, viva, presentation, class, lecture, lab, contest, round, interview;
  - BLOCK: deep work, focus, study, work on, practice, gym, call, meet, meeting;
  - DEADLINE: by, due, submit, deadline, before.
- **Ambiguity rules:**
  - A bare hour 1–7 with no am/pm → PM; 8–11 → AM; 12 → noon.
  - "tonight at 11" → 23:00.
  - **DayClock:** "today" means the DayClock day (04:00 boundary). "today at 2" typed at 01:30 means 14:00 of the current DayClock day. A time already passed today with no explicit day → still today; the sheet just shows it. Never auto-shift.
  - A weekday name that is today → today; "next <weekday>" → +7 days.
  - **DEADLINE wins over MARKER** when "by/due/submit" precede the date.
- **Duration and all-day:**
  - Duration default: `defaultBlockMinutes` for BLOCK; 60 for MARKER with a time; contests use their real length.
  - A MARKER with a date and no time → all-day.
- **Title:** remove the matched date/time/duration phrases and filler ("at", "on", "for"), collapse spaces, capitalise the first letter. "deep work 90 min today at 2" → "Deep work". If nothing is left, use the original text.
- **`colorKind`** follows the kind words: deep work/focus/study → FOCUS; quiz/test/exam → EXAM; contest/round → CONTEST; class/lecture/lab → CLASS; meet/meeting/call with a person → PEOPLE; else PERSONAL; deadline → DEADLINE.

### 5.2 `EventKind` and what the offer does
- **BLOCK** → a timed event.
- **MARKER** → a timed or all-day event.
- **DEADLINE** → **not a calendar event.** The sheet instead offers "Make it a task due Fri" (creates a `Task` with `dueAt`; it becomes a Plan candidate before then). It can still be switched to Marker in C2 if I insist.

### 5.3 `ColourPicker`
- `colorKind` → colorKey via the settings `colourMap`. Defaults:
  - FOCUS = Sage "2";
  - EXAM = Banana "5";
  - CONTEST = Grape "3";
  - CLASS = Blueberry "9";
  - PEOPLE = Peacock "7";
  - PERSONAL = Lavender "1";
  - DEADLINE = Graphite "8".
- Big 3 blocks are always FOCUS (Sage).

### 5.4 `FreeGapFinder`
- **Input:** the busy intervals for a DayClock day (timed events from visible calendars + Orbit blocks), the window (08:00–23:00 for planning), and `minGap = 30 min`.
- **Output:** free gaps, sorted.
- Merge overlapping or touching busy intervals first. All-day events don't block time.
- Times are local; compute in `ZonedDateTime` with the device zone. DST days must not break (test one).
- **`freeSummary`:**
  - total free minutes **between the first and last busy block**, rounded to the half hour, as "About 4 h free between classes";
  - with no events: "A wide-open day.";
  - with one event: "Just one thing on — <title> at HH:MM."

### 5.5 `SlotSuggester` (Big 3 times)
> **Orbit 3:** the suggested length comes from the task's own minutes, not `defaultBlockMinutes` (ORBIT_3_SPEC §5.3).

- For each Big 3 item in order, pick the **first** free gap that fits `defaultBlockMinutes` (90 if the title contains deep work/focus), starting no earlier than 09:00, not overlapping earlier suggestions, and ending by 22:00 (quiet hours start at 22:00 and we don't plan into them).
- No gap fits → no suggestion. The slot just shows "Give it a time?" with no pressure copy.

### 5.6 `CalendarWriter` (data layer, thin, uses `ContentResolver`)
- **Insert:** write to `orbitCalendarId` only:
  - `DTSTART`/`DTEND` (or `ALL_DAY=1` with UTC midnight bounds), `EVENT_TIMEZONE` = the device zone, `TITLE`;
  - `EVENT_COLOR_KEY` = the colorKey, but only if a matching row exists in `CalendarContract.Colors` for that account with `COLOR_TYPE_EVENT`. Otherwise omit it (the calendar colour shows);
  - `DESCRIPTION` = "Added from Orbit".
  - Then save an `OrbitEvent` row.
- **Sync:** after every write, `ContentResolver.requestSync(account, CalendarContract.AUTHORITY, bundle(SYNC_EXTRAS_EXPEDITED, SYNC_EXTRAS_MANUAL))`.
- **Reminders:**
  - Do not write a Reminders row at first. **Verify on the device** (design note (a)) whether Google applies the calendar's default notification after sync.
  - If it does not, insert one `Reminders` row: `METHOD_ALERT`, `fallbackReminderMinutes`; EXAM markers with a time use 30 min.
  - Record which path you took in the milestone report.
- **Update:** by `calendarEventId`.
- **Delete (undo):** by `calendarEventId`, then remove the `OrbitEvent` row.
- **If the event was deleted in Google** (the row is gone on read): drop the `OrbitEvent` row quietly. Never recreate it.
- **Recurring (timetable):** one event per course slot with `RRULE=FREQ=WEEKLY;UNTIL=<semester end, 235959Z>`.

### 5.7 `DayReader`
- Query `CalendarContract.Instances` (so recurring events expand) for the DayClock day `[day 04:00, next day 04:00)`, filtered to `visibleCalendarIds`, excluding cancelled events and those I declined (`SELF_ATTENDEE_STATUS = DECLINED`).
- Map each to a `TimelineItem`: Orbit style when the event ID is in `OrbitEvent` with source BIG3, otherwise Busy, with the event's own display colour.
- Exposed as a `Flow`, refreshed by a `ContentObserver` on `CalendarContract.Instances.CONTENT_URI` (debounced 500 ms), when the screen resumes, and every minute for the now line.

### 5.8 `OverlapAdvisor` (C2)
- If the proposed event overlaps a busy item, return a `GentleNote`:
  - "Your <title> block is HH:MM–HH:MM." / "HH:MM–HH:MM is free. Keeping both is fine too.";
  - the action "Use HH:MM" = the start of the nearest free gap after the clash that fits the duration.
- With no fitting gap, show only "Keeping both is fine too." (no action).
- **Never blocks Add.**
- **C1 special case:** when a MARKER sits inside a class/lecture (exam-in-class), show "Looks like it's during <title> — the same slot." That's just information.

### 5.9 `ContestFeed`
- `GET https://codeforces.com/api/contest.list?gym=false`. This is the **third and last** allowed network call (after Notion and `user.status`).
- Keep `phase == "BEFORE"` contests starting in the next 7 days and cache them in `ContestCache`.
- **Divisions** come from the name: "Div. 1", "Div. 2", "Div. 3", "Div. 4", "Educational"; combined rounds ("Div. 1 + Div. 2") match either.
- Fetch on the existing hourly Codeforces worker (network constraint) and when opening Plan. On failure, show nothing and keep the old cache.
- **Suggest** only when `suggestContests`, the division matches, the start is within the **next 48 h**, it isn't dismissed, and there's no `OrbitEvent` with `sourceRef = "cf:<id>"`.
- **Adding** creates a CONTEST event (Grape, the real duration, title = the contest name).
- **Dismissing:** long-press the suggestion → "Not this one" sets `dismissedAt`.

---

## 6. Screens and behaviour

### 6.1 Permissions (no Figma frame; same language as the notification explainer)
- The first time a calendar feature is needed (opening Plan or Today after this update, or the first C1 offer), show a calm one-screen explainer:
  - "Orbit can show your day while you plan, and add things you choose to your calendar. It only writes to your Orbit calendar."
  - Buttons: **Allow** (requests `READ_CALENDAR` + `WRITE_CALENDAR`) and **Not now**.
- **If declined:** the timelines hide (Today falls back to the old Up next being hidden), the dump offers never appear, and Settings shows one line: "Calendar is off. Turn it on →". No nagging.
- **If allowed but no Orbit calendar is picked:**
  - If a calendar named exactly "Orbit" exists on a Google account, preselect it and tell me once in Settings.
  - Otherwise Settings shows: "Create a calendar called Orbit in Google Calendar on the web, then pick it here." Until then: reading works, writing offers are hidden.

### 6.2 C1 · Dump → "Add to your calendar?" (`42:477`)
- Saving a dump (typed, voice or Enter) always saves the `DumpItem` first. Then run `DumpParser`. If it's non-null, the permission is granted and an Orbit calendar is set, slide up the `CalendarSheet` ~300 ms after the save.
- Dumps from quick capture use the in-sheet chip (QUICK_CAPTURE_SPEC 6.3) instead of C1; locked captures set `calendarOfferPending` and get C1 the next time the Dump tab opens (6.8).
- **Content:**
  - the icon chip (calendar), "FROM YOUR DUMP" / "Add to your calendar?";
  - the `EventPreviewCard`;
  - one Caption line: "It's saved in your dump either way." plus the C1 special case from 5.8 when it applies.
- **Buttons:**
  - **Edit** (secondary, 120dp) → C2;
  - **Add to calendar** (primary orange) → write the event, set `DumpItem.calendarEventId`, mark it triaged (TASK-like, so it stops showing in Plan candidates), show a snackbar "Added to Orbit calendar · Undo" (5 s; Undo deletes the event and restores the dump item);
  - **Not now** (calm) → set `calendarOfferDismissedAt`; never offer again for this item.
- **DEADLINE results:** the sheet title becomes "Make it a task?" and the primary becomes "Task due Fri".
- **Dump inbox item:** once added, show a small 8dp colour dot + "On calendar · Tue 10:00" in its meta.

### 6.3 C2 · Edit before adding (`47:602`)
Same sheet, taller.
- **Fields:**
  - title input (card-raised, Body/lg);
  - **Kind** chips: Time block / Marker / Task with a due date;
  - **When** chips: Today / Tomorrow / Pick a day (an OrbitTheme date picker);
  - **Start** (mono; tap opens an OrbitTheme time picker);
  - **Length** chips: 30m / 60m / 90m / 2h, plus "All day" when Marker;
  - `GentleNote` when the overlap rule applies;
  - **Colour**: `ColourSwatchRow`, with the caption "<Colour> — <reason>. Orbit picks it from the words; change it anytime."
- The primary button reads "Add to calendar · 14:00–15:30" (it updates live). The calm "Keep it as a thought" closes without writing.
- Changing Kind to "Task with a due date" swaps the primary to "Make it a task".

### 6.4 C3 · Plan tomorrow — "Your day" (`42:525`)
Changes to screen 02:
- **After the energy card**, add a section header "YOUR DAY · <WEEKDAY D MON>" with a **Calendar** action (opens the Google Calendar app at that date via `CalendarContract.CONTENT_URI/time/<millis>`). Then the timeline card:
  - the summary from 5.4 (Body/emphasis) and "N events · first at HH:MM · last ends HH:MM" (Caption);
  - `AllDayStrip` if needed;
  - `DayTimeline` for tomorrow (08–23, 32dp/h);
  - the legend: a small dashed swatch + "Dashed = a suggestion. Nothing goes on your calendar until you tap."
- **Timeline items** = tomorrow's events + Orbit Big 3 blocks + suggestions (Big 3 times from 5.5 and contests from 5.9).
- **Big 3 slots:**
  - a slot with a time shows "11:00 · 90m" (mono 11, text/powder);
  - a slot with a suggestion shows "Suggested 17:00" (Label 11, text/powder);
  - otherwise nothing.
  - **Long-press a slot** → small menu: "Give it a time" (suggests or opens the time picker), "Remove time".
- **Accepting a Big 3 suggestion** (tap "+ Add" or the slot's line): it's created as an Orbit event (Sage, title "<n> · <task title>") and the task's `scheduledStart/End` are set. Removing a task from the slots deletes its Orbit event.
- **"Set tomorrow"** never writes calendar events by itself. Untaken suggestions just disappear.
- Remove the old "Tomorrow: N calendar events…" caption row; the timeline replaces it.
- The energy chips are unchanged. The free-time summary is information only; it never changes the energy default.

### 6.5 C4 · Today — "Your day" (`42:579`)
- Replace "Up next · calendar" with "YOUR DAY · TODAY" (+ Calendar action) and the timeline card:
  - the summary "Next: <title> at HH:MM" and "<n> things on today · <free> free before it" (or "Nothing else on today." when empty);
  - `DayTimeline` 07–23 at 26dp/h with the now line;
  - free-gap captions as usual, and the long evening gap may read "5 h free — nothing asked of it".
- Past events render at 55% alpha. No "missed" or "late" wording, ever.
- **Contest suggestions** for today also appear here (dashed, "+ Add").
- Keep the daily-log line "Close the day when you're ready →" below the card after 17:00 (DAILY_LOG_SPEC 6.5).

### 6.6 C5 · Settings → Calendar (`48:638`)
Opens from Settings → "Calendar". Sections:
- **Orbit writes to:** the chosen calendar (dot, name, account) with **Change** (lists writable Google calendars). Caption: "New events go only here, with your calendar's default reminder. Undo removes them; edits update the same event."
- **Show on your day:** every synced calendar with its own colour dot and an `OrbitSwitch`.
- **Event colours** (+ Reset): seven rows (kind → colour name). Tapping a row opens a `ColourSwatchRow` sheet. Caption: "Orbit picks the colour from your words. Red is never used."
- **Contests:** "Suggest Codeforces rounds" switch with its caption; division chips Div. 1 / Div. 2 / Div. 3 / Div. 4 / Educational.
- **Timetable:** "Set up my week" → C6. Once a timetable exists: "<Semester> · N classes · Edit · Remove all".

### 6.7 C6 · Set up my week (`48:778`)
> **Since 3.3:** replaced by the Classes screens in `CLASSES_SPEC.md`.

- **Semester dates:** two white cards (Starts / Ends) that open date pickers.
- **Hero** (the one powder block): "YOUR WEEK", "<n> classes · about <h> h", "Everything else in the week stays yours.", and a Mon–Sat grid (09–18) of white mini-blocks with a Blueberry bar and the course code (Label 9).
- **"Courses · N"** with an **Add course** action. Course cards show the code · name, the room, mono slot chips (tap to edit, long-press to delete) and a dashed "+ slot" chip (a day + start + length picker).
- **Primary:** "Add <n> weekly classes". It writes the recurring events (section 5.6) with `source = TIMETABLE`, then returns to C5 with a snackbar "Timetable added · Undo".
- **"Remove all"** (in C5) deletes every TIMETABLE `OrbitEvent` for that semester after a calm one-line confirmation sheet. This is the only confirmation in the feature.
- **Editing later:** changing a slot updates its recurring event; adding or removing slots adds or deletes events.

---

## 7. Motion (Compose)
If `ANIMATOR_DURATION_SCALE == 0`, everything snaps.

| ID | What | How |
|---|---|---|
| CM1 | Sheet in/out | Slide up 280 ms FastOutSlowIn, scrim fades 0 → 0.3 (200 ms). Drag down to dismiss (= Not now in C1). |
| CM2 | Timeline arrive | Items fade + rise 6dp, staggered 25 ms, first composition per day only. |
| CM3 | Suggestion accepted | The dashed border animates to no border while the fill crossfades white → card-raised (or powder-wash) and the bar alpha 0.55 → 1 (240 ms). The "+ Add" pill crossfades into the time. Light haptic `CONFIRM`. |
| CM4 | Add from C1 | After the write succeeds, the sheet's preview card shrinks into the dump item's dot (shared element, 360 ms), then the sheet closes. |
| CM5 | Now line | Moves once a minute with a 300 ms tween. Never pulses. |

No infinite animations; key every animation off a state change.

---

## 8. Seed data (debug "Seed sample data" must reproduce the frames)
- **Debug fake calendar provider:** a `FakeDayReader`/`FakeCalendarWriter` behind the same interfaces, so screenshots don't depend on my real calendar. Toggle it in the Debug section ("Use fake calendar").
- **Today, Mon 9 Nov:**
  - MA101 · Lecture 10:00–11:00 (Blueberry);
  - Dentist 12:00–13:00 (Peacock);
  - Orbit Big 3 block "2 · Fix login page" 14:00–16:00 (Sage);
  - Call home 21:00–21:30 (Lavender);
  - now = 07:42.
- **Tomorrow, Tue 10 Nov:**
  - MA101 · Lecture 09:00–10:00 (Blueberry);
  - CS101 quiz 10:00–11:00 (Banana, from dump);
  - Orbit "1 · Draft project report" 11:00–12:30;
  - CS101 · Lab 14:00–17:00 (Blueberry, weekly);
  - Robotics club sync 18:00–19:00 (Peacock).
  - Suggestions: "2 · Reply to Sam" 17:00–18:00 and "Codeforces Round (Div. 2)" 20:05–22:20.
- **Dump inbox:** "CS101 quiz tomorrow at 10" (Just now) on top of the existing items; for C2, "deep work 90 min today at 2".
- **C6:** semester 4 Jan – 30 Apr; courses CS301, CS302 (with a 3h Tue lab), MA201, HS103, EE201 → 11 slots, matching the grid.

---

## 9. Testing and the bug pass (required)

**Unit tests (JVM):**
- **`DumpParser`** with a table of at least 30 cases, including every example on the spec board:
  - "CS101 quiz tomorrow at 10" → MARKER, tomorrow 10:00, 60m, EXAM.
  - "deep work 90 min today at 2" → BLOCK, 14:00, 90m, FOCUS, title "Deep work".
  - "call home sunday 9pm" → BLOCK, Sun 21:00, PERSONAL/PEOPLE.
  - "submit CS101 report by Friday" → DEADLINE, Fri.
  - "codeforces round tue 8:05pm" → CONTEST, 20:05.
  - "midsem on 14 nov" → MARKER, all-day.
  - "today at 2" at 01:30 → the same DayClock day, 14:00.
  - "gym tonight" → 21:00.
  - "2-4 lab" → 14:00–16:00.
  - "buy milk" → null.
  - "next tue" on a Tuesday → +7.
- **`FreeGapFinder`:** overlaps merge; touching blocks merge; all-day events ignored; a DST transition day; an empty day; a single event.
- **`SlotSuggester`:** the first-fit order; no overlap between suggestions; respects 09:00–22:00; no fit → none.
- **`OverlapAdvisor`:** the nearest fitting gap after the clash; no gap → note without action; the exam-in-class wording.
- **`ColourPicker`:** the defaults, a user override, and the fallback when the account has no colour keys.
- **`ContestFeed`:** a fixture with Div. 1+2, Educational, gym rounds excluded, past contests excluded, the 48h window, dismissed and already-added.
- **Migration:** existing tasks, dumps and habits survive; the new columns are null.

**Instrumented tests (calendar provider on an emulator with a Google account, or a local test calendar created with `ACCOUNT_TYPE_LOCAL` + `CALLER_IS_SYNCADAPTER`):** insert → read back via Instances → update → delete; RRULE expands to the right weekly instances; colour key applied.

**Compose UI tests:**
- Saving a dump with a time shows the sheet; "Not now" never shows it again for that item.
- Add → the timeline shows a solid block; Undo removes it.
- Accepting a Big 3 suggestion turns dashed → solid and sets the slot time.
- The C2 "Use 16:00" pill moves the start and updates the button label.

**Manual bug pass.** Check every row and record the results in the milestone report:

| # | Scenario | Expected |
|---|---|---|
| 1 | Calendar permission denied | No sheets, timelines hidden, one Settings line; no crashes |
| 2 | No Orbit calendar picked | Reading works, write offers hidden, Settings hint |
| 3 | Airplane mode, Add from C1 | The event is written locally and syncs later; no error UI |
| 4 | Event deleted in Google Calendar | It disappears from Orbit; the `OrbitEvent` row is cleaned up; never recreated |
| 5 | Event moved in Google Calendar | The timeline shows the new time; the Big 3 slot time updates |
| 6 | Double-tap Add | One event |
| 7 | Dump at 01:30 "today at 2" | 14:00 the same DayClock day |
| 8 | Time zone change | Times recompute; no duplicates |
| 9 | 20+ events in a day | The timeline stays readable; tiny events get a 22dp minimum height; no overlap glitches (side-by-side lanes for overlapping events, max 2 lanes, then a "+n" chip) |
| 10 | Font scale 1.3 on C1–C6 | Nothing clipped; the sheets scroll |
| 11 | Animations off | Everything snaps |
| 12 | Contest fetch fails | No suggestion, no error |
| 13 | Timetable add, then Remove all | All weekly events gone from Google Calendar after sync |
| 14 | Visual audit of every C screen | One powder hero, ≤1 orange, no red, Google colours only as bars and dots |
| 15 | Default reminder | Verified on the device per 5.6 and noted in the report |

---

## 10. Milestones (commit after each)

- **CM1 · Data + domain:** the migration, entities, DataStore keys, `DumpParser`, `FreeGapFinder`, `SlotSuggester`, `OverlapAdvisor`, `ColourPicker` and `ContestFeed` logic, all with unit tests. **Done when** all tests pass.
- **CM2 · Calendar plumbing:** the permission explainer, `DayReader` (Instances + observer), `CalendarWriter` (insert/update/delete/RRULE/colour/sync), the reminder verification, the fake provider for debug, and the instrumented tests. **Done when** an event added from a debug button appears in the Google Calendar app on the phone in the right colour, and undo removes it.
- **CM3 · Day-aware screens:** `DayTimeline` + `TimelineEvent` + `AllDayStrip`; C3 and C4; Big 3 times; contest suggestions; CM2/CM3/CM5 motion. **Done when** the seeded C3 and C4 screenshots match `42:525` / `42:579`.
- **CM4 · Dump → calendar:** `CalendarSheet`, C1, C2, the inbox "On calendar" meta, undo, CM1/CM4 motion. **Done when** the seeded C1 and C2 match `42:477` / `47:602`, and a real dump lands on my phone's Google Calendar.
- **CM5 · Settings + timetable + polish:** C5, C6, Remove all, and the full section 9 bug pass with final screenshots next to Figma.

---

## 11. Edits to existing files

- **`docs/ORBIT_SPEC.md`:**
  - §3 table: add the rows from section 2.
  - §4.1: add the `cal/*` tokens with the "bars and dots only" rule.
  - §5 Today: "Up next · calendar" is replaced by "Your day" (CALENDAR_SPEC 6.5).
  - §5 Plan tomorrow: the calendar caption line is replaced by "Your day" (CALENDAR_SPEC 6.4).
  - §8 Calendar: now read **and write** (write only to the Orbit calendar, only on a tap).
  - §9 Network: "no network calls except Notion and the Codeforces public API (`user.status`, `contest.list`)".
- **`docs/DAILY_LOG_SPEC.md` §5.4:** note that `contest.list` is also allowed (see CALENDAR_SPEC 5.9).
- **`CLAUDE.md`:** add one line under the spec lines: "Calendar addendum: docs/CALENDAR_SPEC.md (C1–C6). Orbit only writes to the Orbit calendar, only when I tap. Dashed = suggestion; Google colours are bars/dots only; a clash is a note, never a warning."
