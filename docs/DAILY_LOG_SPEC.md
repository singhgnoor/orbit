# Orbit — Daily Log addendum (Claude Code brief, part 2)

This extends `docs/ORBIT_SPEC.md`; read it first. Everything in its §1 (philosophy) and §4 (design system) still applies, and **§1 overrides this document** wherever they disagree. Where this document doesn't cover something, choose the calmest, simplest option and note it in your milestone report.

---

## 0. How to work

1. Save this file unchanged as `docs/DAILY_LOG_SPEC.md`. Then apply the small edits to the existing spec and `CLAUDE.md` listed in section 11.
2. Write a half-page design note **before** coding each of these, in `docs/notes/`:
   - (a) sleep guessing from screen events;
   - (b) the sleep dial gesture math;
   - (c) how auto anchors and manual taps merge.
3. Show me a plan of 10 lines or fewer covering the milestones in section 10, then wait for my "go". After that, work through them **without stopping**, except for:
   - a build error you can't resolve after three attempts;
   - a decision that would contradict spec §1.
4. Use the same loop as before after every screen: build → install → screenshot → compare with the Figma node → fix drift. Commit after each milestone.
5. **The bug pass in section 9 is mandatory.** A milestone isn't done until its tests pass and its section 9 rows are checked.

---

## 1. What this is

A **daily log** with two small moments, not a questionnaire:
- **Morning (about 10 seconds):** confirm last night's sleep and see a sleep score.
- **Evening (about 30 seconds):** close the day by lighting up your daily anchors (habits done at least once a day), picking a mood and what shaped it, then sealing the day. Each day becomes a star in a month "sky".

Design intent, in priority order. Treat any violation as a bug:
1. **It starts mostly filled.** Auto anchors fill themselves in (section 5); I only confirm.
2. **Every input is one tap.** Text is always optional. The "what shaped it" chips appear only after a mood is picked.
3. **Collect, don't judge.** A day with no log is a soft outline. There are no gaps, no red, no "missed".
4. **No submit pressure.** Everything saves on every tap. "Seal the day" is a small ritual, never required.
5. **No new notifications.** The log is reached through the existing 07:30 brief and the evening flow (section 6.5).

---

## 2. Design source

Figma file `qnVdIo12tFyUCWLpYyPrJ4`, page **"Orbit — Daily log"** (`30:469`). Use `get_screenshot` / `get_design_context` on these nodes. All text in them is sample data.

| # | Frame | Node ID |
|---|---|---|
| L1 | Close the day (evening, full scroll) | `33:472` |
| L2 | Good morning, sleep (full scroll) | `34:554` |
| L3 | Day sealed (moment) | `35:603` |
| L4 | Choose your anchors (full scroll) | `35:742` |
| — | Spec board: principles, motion M1–M8, sleep score, auto-fill | `36:717` |
| — | Daily log components (icon set + Anchor tile) | `31:469` |
| — | Anchor tile component set (State=Empty/Done) | `31:555` |

L1, L2 and L4 are drawn at their full scroll length. In the app they scroll inside the normal 412×917 viewport, with the nav bar fixed.

---

## 3. Design additions to `OrbitTheme`

**New colour tokens.** Low moods are quiet umber, never red.

| Token | Hex |
|---|---|
| mood/happy | `#3E7A77` |
| mood/calm | `#A8C9C8` |
| mood/okay | `#E6DFD3` |
| mood/sad | `#9C958A` |
| mood/drained | `#6B655C` |

**New components** (each with `@Preview`s):
- **`AnchorTile`**
  - Layout: white card, radius xl, 16dp padding, half width in a 2-column grid. Top row: a 40dp icon chip (powder-wash; white when done) on the left, a 24dp done mark on the right. Then the name (Body/strong), the detail (Caption, secondary) and the status (Caption).
  - **Empty:** the mark is a dashed hairline circle; the status reads "Tap when done" in text/muted.
  - **Done:** powder-wash fill, 1dp accent/powder border, filled text/powder circle with a white check; the status ("Done · 07:40" or "Auto · from Codeforces") in text/powder.
  - **Partial** (counted anchors such as Codeforces 2/3): Empty styling, with the detail reading "2 of 3 problems".
- **`DayRing`**
  - Canvas, 112dp, on the powder hero: one arc segment per active anchor, 0.16 rad gaps, stroke = 18% of the radius.
  - Done segments use text/on-powder; open segments are white at 55%. The centre shows "3/4" (Title/md) above "anchors" (Caption).
- **`MoodOrbs`**
  - Five 36dp circles in mood colours, labelled Happy / Calm / Okay / Sad / Drained.
  - The selected orb grows to 40dp and gets a 52dp text/powder halo ring, with a Label in text/primary.
- **`SkyStrip`**
  - The last 14 days as 16dp mood-coloured dots in a white card. An unlogged day is a 1.5dp hairline ring. Today, not yet sealed, is an 18dp dashed text/powder ring.
- **`MonthSky`**
  - A Monday-first 7-column grid with 28dp cells. Logged days are mood dots; unlogged past days are hairline rings; future days are 4dp hairline dots.
  - Today, just sealed, gets a 28dp accent/racing ring: the screen's one orange element.
  - A legend sits below.
- **`SleepDial`**
  - 248dp. The track is a card-raised ring (inner radius 84%). The sleep arc is accent/powder from bedtime to wake.
  - A thin target-window arc (text/powder at 45%) sits just inside. There are 24 hour ticks, with labels 00/06/12/18 in Caption muted.
  - Two 34dp white handles with a soft shadow and moon/sun icons. The centre shows the duration in Title/lg above "asleep".
  - 00:00 is at 12 o'clock and time runs clockwise.
- **`SleepScoreHero`**
  - The powder hero: an 84dp score ring (white 55% track, text/on-powder arc), "SLEEP SCORE" kicker, label (Title/sm), and a delta caption.
  - Below: three factor rows (label, value with points, 6dp bar).
- **`WeekSleepChart`**
  - Floating bars from bedtime to wake on a 22:00 → 10:00 vertical axis over a powder-wash target-window band. Today's bar is text/powder; the others are accent/powder. Weekday labels go below.

---

## 4. Data model (Room migration; do not drop existing data)

Anchors **are** habits. Extend the existing `Habit` / `HabitCheck` so there's one source of truth, and keep the Rhythms (03) screen working from the same tables.

- `Habit` += `kind` [MANUAL | AUTO_CODEFORCES | AUTO_PLAN | AUTO_DUMP_CLEARED | AUTO_STEPS | AUTO_NO_PHONE_MORNING | AUTO_SCREEN_OFF | AUTO_FOCUS_BLOCK], `target: Int = 1`, `unit: String?` ("problems", "min", "pages", "steps"), `moment` [MORNING | EVENING | ANY], `icon: String` (a key from the icon set), `activeInLog: Boolean`.
- `HabitCheck(habitId, date)` += `value: Int`, `source` [MANUAL | AUTO], `at: Instant`. It is done when `value >= target`.
- New `MoodEntry(date PK, mood` [HAPPY | CALM | OKAY | SAD | DRAINED]`, reasons: Set<String>` (TypeConverter, comma-joined)`, note: String?, loggedAt, sealedAt: Instant?)`.
- New `SleepEntry(date PK` = the **wake** date via DayClock`, bedAt: Instant, wakeAt: Instant, source` [HEALTH_CONNECT | SCREEN_GUESS | MANUAL]`, confirmedAt: Instant?)`.
- **Settings (DataStore):**
  - `codeforcesHandle` (blank = the auto anchor falls back to manual);
  - `sleepTargetMinutes = 450`;
  - `targetMidpoint = 04:15`;
  - `logMorningUntil = 12:00`;
  - `logEveningFrom = 17:00`;
  - `usageAccessExplained: Boolean`.
- **Wind-down (09) and mood:** `DayPlan.feeling`/`reflection` become legacy. The 09 reflection chips now write to `MoodEntry`, mapped Heavy→DRAINED, Okay→OKAY, Good→HAPPY, with the one-line field stored as `note`. L1 then shows that mood preselected. Migrate any existing rows the same way.

**Default anchors on first run** (also the debug seed):
- Codeforces: AUTO_CODEFORCES, target 3, "problems", EVENING.
- Meditate: MANUAL, "5 minutes", ANY.
- Plan tomorrow: AUTO_PLAN, EVENING.
- Read: MANUAL, "10 pages", EVENING.

Mood and Sleep are always on and aren't anchors.

---

## 5. Domain logic (pure Kotlin in `domain/`, all unit tested)

### 5.1 `SleepScore`
```
duration    = 45 × min(asleepMin / targetMin, 1)                       // long sleep never penalised
consistency = 30 × max(0, 1 − |bedtime − median(prev 7 bedtimes)| / 90)  // circular minutes around midnight
timing      = 25 × max(0, 1 − max(0, midpoint − targetMidpoint) / 120)
score       = round(duration + consistency + timing)                    // 0..100
```
- **Bedtime differences are circular.** Map times to minutes relative to 18:00 so 23:50 and 00:20 are 30 minutes apart. Unit-test this.
- **With fewer than 3 previous nights**, consistency = 24 (a neutral 80%) and the caption reads "Building your baseline · N more nights".
- **Labels:** ≥85 "Great night", 70–84 "Solid night", 55–69 "Okay night", <55 "Light night". Never "bad", "poor" or red.
- **Delta:** "+N on your 7-day average" only when N ≥ 1 and there are at least 3 nights. Otherwise show nothing, or "A lighter night — one idea for tonight below." when the score is below the average.
- **Sample check** (it must equal the Figma frame): asleep 6h55 (target 7h30), bedtime 40 min off the median, midpoint 04:37 → 41.5 + 16.7 + 20.4 → **78**.

### 5.2 `TonightTip`
- **Inputs:** the last 7 entries plus a typical wake time (median of the last 7 wakes).
- Try moving bedtime earlier by 15, 20, then 30 minutes, keeping the typical wake time. Pick the **smallest** shift that adds ≥4 points. Copy: "Tonight: lights out by HH:MM" / "N minutes earlier lands you around S — mostly from <biggest factor>. Just a thought: Orbit won't remind you after 22:00."
- If no shift adds 4 points: "Same bedtime as last night is the win tonight."
- If the score is ≥85: "Whatever you did, keep it."
- The tip is **text only**. Never schedule a notification for it.

### 5.3 `SleepGuesser`
- **Order of sources:**
  1. Health Connect `SleepSessionRecord`, if the permission is granted and a session ended in the last 18h.
  2. Otherwise `UsageStatsManager.queryEvents` (`SCREEN_NON_INTERACTIVE` = 16 / `SCREEN_INTERACTIVE` = 15) from 18:00 yesterday to now.
- **Screen-event rules:**
  - Merge non-interactive gaps separated by phone use shorter than 5 minutes.
  - Take the **longest** gap that starts between 21:00 and 05:00, ends between 04:00 and 13:00, and lasts 3–14 h.
- **If nothing qualifies**, prefill from the last confirmed entry's clock times, or 00:30 → 07:30. The L2 caption then reads "Set your times — drag either end."
- The guess is saved as unconfirmed. Dragging a handle or tapping anywhere outside the dial confirms it (`confirmedAt`).
- Only confirmed entries count toward baselines and the week chart. Unconfirmed nights show at 40% opacity.

### 5.4 `CodeforcesCounter`
- `GET https://codeforces.com/api/user.status?handle={h}&from=1&count=100`. Count **distinct** `(contestId, problem.index)` with `verdict == "OK"` and `creationTimeSeconds` inside the DayClock day (04:00 → 04:00 local).
- Fetch on opening Log and hourly through WorkManager (network constraint).
- On failure, fail silently, keep the tile tappable, and show nothing scary.
- This is the **second allowed network call** (after Notion). Add the INTERNET permission if it isn't there. No other endpoints.
- `contest.list` is also allowed (the third and last call; see CALENDAR_SPEC 5.9).

### 5.5 `AnchorStatus` (the merge rule)
- **Auto can only add.** `value = max(manual, auto)`. An auto source never un-checks a manual check.
- Long-pressing an auto-done tile shows "Undo for today": it sets a manual override to 0, and auto is ignored for that anchor today.
- **XP:** +15 the first time an anchor reaches its target each day (the existing check-in rule). Undo removes that event, which is the only removal allowed.
- **Auto sources:**
  - AUTO_PLAN = tomorrow's `DayPlan.setAt` is inside today.
  - AUTO_DUMP_CLEARED = zero untriaged dump items after 17:00, provided there were any today.
  - AUTO_STEPS = Health Connect steps ≥ target.
  - AUTO_NO_PHONE_MORNING = no interactive event in the first `target` minutes after the confirmed wake.
  - AUTO_SCREEN_OFF = no interactive event after the target clock time.
  - AUTO_FOCUS_BLOCK = a calendar event ≥ 90 min whose title contains "Focus" or "Deep work".

### 5.6 `LogMode`
- **MORNING** when the time is before `logMorningUntil` and today's sleep isn't confirmed.
- **EVENING** when the time is at or after `logEveningFrom`.
- **DAY** otherwise.
- A manual switch always wins until the next app start.

### 5.7 Sealing and XP
- **Seal the day:** sets `MoodEntry.sealedAt`, creating the entry with mood null if needed (the star is then drawn as an okay-coloured dot). Awards +10 XP **once per day**, whether the mood came from L1 or 09.
- Sealing is reversible until 04:00. It's idempotent: double taps must not double-award.

---

## 6. Screens and behaviour

### 6.1 Log tab (replaces "Habits" in `OrbitNavBar`; same flame icon, label "Log")
- One screen, `LogScreen`. Under the title there's a small chip row (the existing Chip style): **Morning · Evening · Week**, preselected by `LogMode`.
- **Week** shows the existing Rhythms & treats (03) content unchanged.
- **DAY mode** shows the Evening layout without the Seal button and the sky caption.

### 6.2 L1 · Close the day (`33:472`)
> **Orbit 3:** replaced by step 1 of the one evening flow (ORBIT_3_SPEC §7). The day still seals with +10 XP once.

- **Header:** "SUNDAY · CLOSE THE DAY" / "Today, in a few taps".
- **Hero (the one powder block):** `DayRing` plus "Nearly a full orbit" (Title/sm). The body copy adapts:
  - Names the auto anchors that filled themselves in, then "Tap the rest — or don't. The day still counts."
  - When everything is done: "A full orbit. Nothing else needed."
  - When nothing is done: "Tap whatever happened. Even one counts."
- **"Daily anchors" with an Edit action** (opens L4), then a 2-column grid of `AnchorTile`s, ordered by `Habit.order`. Tapping toggles a MANUAL tile. Counted anchors (Codeforces) open a tiny inline stepper (0…target dots) on tap instead.
- **Mood card:**
  - "And you?" (Title/sm) with "one tap" (Caption muted) on the right, then `MoodOrbs`.
  - After a pick, reveal "What shaped it?" and multi-select chips: Deep work, People, Good sleep, Workout, Exams, Tired, Health, Weather. Long-press a chip to rename it; the set is user-editable.
  - Then the optional field "One line, if you feel like it…" (saves on blur).
- **"Your sky · November" with a Month action** (opens the month view, which is the L3 grid without the seal copy), then `SkyStrip` and its caption.
- **The orange Seal the day button**, with the caption "Saved as you tap. Sealing just adds today to your sky." Once sealed, it becomes a calm "Sealed · undo" text link.

### 6.3 L2 · Good morning, sleep (`34:554`)
- **Header:** "MONDAY · GOOD MORNING" / "How did you sleep?" (after confirming: "Morning, Singh").
- **Dial card:** `SleepDial`, two pills "Bed 01:10" / "Woke 08:05" (mono values), and the caption about the guess. Tapping a pill opens a time picker styled with OrbitTheme as the accessible alternative to dragging.
- **Hero:** `SleepScoreHero`, recomputed live while dragging (throttled to once per frame).
- **Tonight tip card** (white; moon icon in a powder-wash chip).
- **"This week" with a Details action** (opens a sheet with 4 weeks of bars and the average score), then `WeekSleepChart` and its caption.
- **"Morning anchors":** mini tiles for anchors with `moment == MORNING`, in a 3-column row. Hide the section when there are none.

### 6.4 L3 · Day sealed (`35:603`)
- Opens after sealing (and only then); the Month action from L1 reuses its grid.
- "SUNDAY · SEALED" / "Today counted." / "Rest well. Nothing else is asked of you tonight."
- **Hero:** today's star (mood colour) plus "Happy · 3 of 4 anchors", the anchors done, and "Shaped by …" (omit that line if no reasons were picked).
- **Month card:** `MonthSky` with "N stars so far" (the number of logged days this month).
- Footer: "Quiet until 07:30 · sleep log waits for you in the morning" with a moon icon, and the calm **Goodnight** button, which returns to Today.

### 6.5 Entry points (no new notifications)
- **07:30 morning brief** (already scheduled when a plan exists): add the action **"Log sleep"**, which deep-links to Log in MORNING mode. If there's no plan, there's still no notification; Log simply opens in MORNING mode the first time I open it.
- **Wind-down (09):** below "Orbit stays quiet until 07:30.", add the text link "Close the day →" (Label, text/powder), which opens L1. Hide it once the day is sealed.
- **Today (01):** after 17:00, if the day isn't sealed, show the line "Close the day when you're ready →" under the calendar section (Caption, text/powder). Never a badge.

### 6.6 L4 · Choose your anchors (`35:742`)
- **Active list:** drag handles reorder it (`Habit.order`). Swipe left to remove; this archives the anchor and keeps its history. Source tags read "Auto · Codeforces" (powder-wash) or "Tap" (card-raised).
- **Always on:** Mood and Sleep rows, not removable.
- **"Ideas to try":** grouped Body / Mind / Work & study / People, exactly as in the frame. "+" adds the idea with its default target and moment.
  - The first time an AUTO idea that needs a permission is added, show a calm one-screen explainer, then the system flow. Usage access → `Settings.ACTION_USAGE_ACCESS_SETTINGS`; Health Connect → its permission contract.
  - If I decline, the anchor stays and works as manual. No nagging.
- **Codeforces handle:** adding or tapping the Codeforces anchor asks once for the handle.
- **With 6 or more anchors**, show one caption: "That's a lot for one day — 3 to 5 tends to stick." Never block adding.

---

## 7. Motion (Compose). Match the spec board `36:717`
If `Settings.Global.ANIMATOR_DURATION_SCALE == 0`, every animation below snaps instantly.

| ID | What | How |
|---|---|---|
| M1 | Tile tap | Press: `graphicsLayer` scale 0.97, `spring(dampingRatio = 0.6f, stiffness = StiffnessMedium)`. Fill: circular reveal from the touch point; animate a clip-circle radius 0 → diagonal over 320ms `FastOutSlowInEasing`. Check: animate a path-trim of the check stroke 0→1, 220ms, 80ms delay. Haptic: `HapticFeedbackConstants.CONFIRM` (API 30+), else `CONTEXT_CLICK`. Un-toggle reverses it, without the haptic. |
| M2 | Day ring | The segment's sweep fraction goes 0→1 with `animateFloatAsState(tween(450, easing = EaseOutCubic))`. The centre count uses `AnimatedContent` (slide up 8dp + fade). |
| M3 | Auto arrival | The first time an auto tile turns done while Log is visible (or on first view that day), run a single diagonal shimmer (a linear-gradient brush offset animated over 600ms), then fade in the status. It never loops. |
| M4 | Mood | The selected orb springs 36→40dp and its halo draws in (arc sweep 0→360°, 260ms). Other orbs fade to 60% alpha (200ms). The "What shaped it?" block uses `AnimatedVisibility(expandVertically + fadeIn)`, and its chips stagger in 30ms apart. |
| M5 | Seal the day | A shared element from the SkyStrip "today" dot to the MonthSky cell (one overlay star flying between the two measured positions, 600ms `EaseInOutCubic` along an arc; not `SharedTransitionLayout`, which laid the whole app out twice all day). On landing: scale keyframes 1.0→1.12→1.0 (240ms), then the orange ring fades in (200ms). L3's other content fades in 150ms after landing. **No confetti, no particles, no badge.** |
| M6 | Sleep dial drag | In `pointerInput { detectDragGestures }`, hit-test the nearest handle (within 28dp). Angle = `atan2(y − c, x − c)`; minutes = `((angle + π/2).mod(2π)) / 2π × 1440`, snapped to 5. Clamp the duration to 1–16h. Haptic `CLOCK_TICK` on every 15-minute boundary crossed. The arc, centre text and pills update live; the nearest hour label animates to text/secondary. Add `semantics { customActions "+5 min" / "−5 min" }` on each handle. |
| M7 | Score reveal | The first open each day only: the ring sweep and number count up 0→score over 800ms with `EaseOutQuart` (an `Animatable` driving both). Factor bars grow left to right, staggered 80ms. Later opens show the final values instantly. |
| M8 | Week chart | Each bar grows from the band centre to its full extent (400ms, 40ms stagger, today last). |

General motion rules: no infinite animations anywhere; never animate on every recomposition (key off state changes); everything stays at 60fps on a mid-range device. Check this with the Layout Inspector recomposition counts on L1 while toggling tiles.

---

## 8. Seed data (debug "Seed sample data" must reproduce the frames)

- **Anchors:** the four defaults. Today: Codeforces auto 3/3, Meditate manual at 07:40, Plan tomorrow auto at 21:12, Read open.
- **Moods for 1–8 Nov 2026:** 1 calm, 2 happy, 3 okay, 4 *none*, 5 drained, 6 sad, 7 calm, 8 happy, with reasons Deep work + People. Fill the earlier 14-day strip similarly.
- **Sleep:** the 7 nights before today (oldest first, bed → wake): 23:50→07:20, 00:10→07:30, 00:20→07:30, 00:30→07:45, 00:30→07:40, 00:40→07:50, 01:00→08:00, all confirmed. Today: 01:10→08:05, unconfirmed, source SCREEN_GUESS. This makes the median bedtime 00:30, so today is 40 min off and the score is **78**, matching the hero.
- The week-chart bar heights and the tip's exact time in the Figma frame are illustrative. Match the layout and styling, but let the seed data and `TonightTip` decide the numbers.
- **Codeforces handle:** blank in seed data. Use a fake fetcher in debug that returns 3.

---

## 9. Testing and the bug pass (required)

**Unit tests (JVM):**
- **`SleepScore`:**
  - the Figma sample = 78;
  - a perfect night = 100;
  - asleep > target never exceeds 45;
  - circular bedtime across midnight (23:50 vs 00:20 = 30 min);
  - fewer than 3 nights → consistency 24.
- **`TonightTip`:** picks the smallest qualifying shift; has a "no shift helps" branch and a "≥85" branch.
- **`SleepGuesser`:**
  - merged gaps;
  - phone checks at 03:00 (<5 min, merged);
  - no qualifying gap → fallback;
  - wake after 12:00;
  - entry date = wake date with the 04:00 boundary.
- **`CodeforcesCounter`:** a JSON fixture with duplicates, WRONG_ANSWER, submissions at 03:59 vs 04:01, and yesterday's ACs.
- **`AnchorStatus`:**
  - auto never un-checks manual;
  - undo override;
  - XP awarded once per anchor per day;
  - undo removes it.
- **`LogMode`:** the boundaries at 11:59 / 12:00 / 16:59 / 17:00.
- **Sealing:** idempotent; +10 XP once even with mood saved from both 09 and L1.
- **Migration:** a Room migration test from the previous schema keeps habits and checks and maps feelings to moods.

**Compose UI tests:**
- Tap a tile → done state and ring count update.
- Pick a mood → chips appear.
- Seal → L3 shows the sealed star.
- Dragging the dial handle changes the duration text.
- The "+5 min" semantic action works.

**Manual bug pass.** Check every row and record the results in the milestone report:

| # | Scenario | Expected |
|---|---|---|
| 1 | Log at 03:59 and at 04:01 | 03:59 counts as yesterday; 04:01 is a new day |
| 2 | Sleep from 23:30 to 06:30 | Correct 7h00m; the entry belongs to the wake date |
| 3 | No usage access, no Health Connect | Fallback times and the "Set your times" caption; no errors |
| 4 | Airplane mode, Codeforces anchor | The tile stays manual and tappable; no error UI |
| 5 | Font scale 1.3 on L1/L2/L4 | Nothing clipped; tiles grow in height |
| 6 | Rotate and kill the process mid-log | All taps persisted; the dial position is restored |
| 7 | Double-tap Seal | One seal, one XP award |
| 8 | Undo an auto anchor, then auto fires again | Stays undone for today |
| 9 | Change the time zone or time | Day and sleep math recompute; no duplicate entries |
| 10 | Fresh install (release) | Default anchors, empty sky, sleep fallback; no crashes |
| 11 | Month starts on a Sunday (Nov 2026) / 31-day months | The grid offset (Monday-first) and the last row are correct |
| 12 | Animations off in Developer options | Everything snaps; no stuck states |
| 13 | Six or more anchors | The gentle caption shows; adding still works |
| 14 | Visual audit of every Log screen | One powder hero, ≤1 orange, no red, no borders except selected/done |

---

## 10. Milestones (commit after each)

- **LM1 · Data + domain:** the migration, entities, DataStore keys, and every `domain/` class in section 5 with its unit tests. **Done when** all tests pass.
- **LM2 · Evening:** Log tab and nav rename, L1, L3, the new components, the 09/Today entry links, and M1–M5. **Done when** the seeded L1 and L3 screenshots match `33:472` / `35:603`.
- **LM3 · Morning:** L2, `SleepDial`, the score, the tip, the chart, `SleepGuesser` (usage stats), the morning brief "Log sleep" action, and M6–M8. **Done when** the seeded L2 matches `34:554` and the sample score is 78.
- **LM4 · Anchors + auto sources:** L4, permission explainers, Codeforces via WorkManager, plan and dump auto anchors, then Health Connect steps/sleep and the calendar focus block. **Done when** each auto source has been checked on the device.
- **LM5 · Polish + bug pass:** everything in section 9, the recomposition check, and the final screenshots next to Figma.

---

## 11. Edits to existing files

- **`docs/ORBIT_SPEC.md`:**
  - §3 table: add the rows from section 2 above.
  - §4.1: add the mood tokens.
  - §4.4: the nav tabs become Today / Plan / Log / Dump.
  - §5 Rhythms: now the "Week" view inside Log.
  - §9 Network: "no network calls except Notion **and the Codeforces public API**".
- **`CLAUDE.md`:** add one line under the spec line: "Daily log addendum: docs/DAILY_LOG_SPEC.md (L1–L4, sleep score, auto anchors). Auto can only add; the log never judges."
