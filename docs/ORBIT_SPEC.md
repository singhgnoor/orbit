# Build Orbit — Android app (Claude Code brief)

You are building **Orbit**, a personal Android productivity app, from an existing Figma design. This brief has everything you need. Read all of it once before you start. Every decision you need is already made below; where something is not covered, choose the calmest, simplest option that matches the philosophy and note it in your milestone report. Don't stop to ask me about it.

---

## 0. How to work

1. **First, save this brief and set up project memory.**
   - Save this entire brief, unchanged, to `docs/ORBIT_SPEC.md` in the repo.
   - Create `CLAUDE.md` at the repo root from section 13.
   - Copy the `brand/` folder I've placed next to this brief into the repo root. If it isn't there, recreate the files from section 6.3.
2. **Then show me a plan of 15 lines or fewer** (the milestones from section 11, plus anything you would change) and wait for my "go". After that, work through the milestones **without stopping**, unless one of these happens:
   - a build error you can't resolve after three attempts;
   - a decision that would contradict section 1.
3. **Track work as a task list**, one task per milestone item, and tick items off as they finish.
4. **Work in small, verified steps.** After each screen or feature:
   - run `./gradlew assembleDebug`;
   - install and screenshot it (section 12);
   - compare the screenshot against the Figma frame;
   - fix any visual drift before moving on.
5. **Commit at the end of every milestone** with a clear message. Never commit secrets (the Notion token lives only on the device).
6. **Write a short design note before coding these three tricky parts**, in `docs/notes/`, half a page each:
   - (a) alarm and notification scheduling across reboots, time changes and quiet hours;
   - (b) the splash → intro handoff;
   - (c) the 04:00 day-boundary logic.

   Then implement each one.
7. **I last did Android years ago, in Java and XML.** Keep the code clean and readable. Add a one-line comment wherever an Android API is non-obvious (why a receiver exists, why a flag is set). No clever abstractions.

**End-of-milestone report** (keep it short):
- What works.
- Screenshots taken, with paths.
- Any decision you made that this brief didn't specify.
- Known gaps.

---

## 1. Product and philosophy (overrides everything else)

Orbit is my one place for **reminders, thoughts, plans and progress**, replacing Notion + Google Calendar + paper. It is Android-only, for my own phone, and not for release.

> **A little more life, a little less chaos.**
> You have enough on your mind. Let this app take care of the rest.
> Your reminders. Your thoughts. Your plans. Your progress.
> One space. Your pace. Your life.

**The one rule: never make the user feel unproductive.** Orbit exists to protect me from burnout, not to become another source of pressure. It reduces cognitive load and never creates work. It helps me remember, organise, prioritise and reflect while respecting my energy, attention and personal time. The interface should make me feel organised, not overwhelmed.

Hard product rules. Treat any violation as a bug:
- **Nothing resets and nothing is taken away.**
  - "Planned days", habit check-ins and *lifetime XP* only ever increase.
  - There are no streaks that break and no freeze tokens.
- **A missed task is not a failure.** Unfinished tasks quietly become candidates for the next plan. There is no "overdue" label, no red, and no count of missed items, anywhere.
- **A rest day is not lost progress.** Rest days are first-class and shown as part of the rhythm.
- **No pressure UI:**
  - no countdowns;
  - no "at risk" states;
  - no escalating nudges;
  - no guilt copy ("don't let them down", "save your streak");
  - no unread badges;
  - no confetti.
- **Every nudge offers an easy out** ("Not tonight"). There are at most **two notifications per evening**, with quiet hours from **22:00 to 07:30**. *(Orbit 3: the two-per-evening cap covers plan nudges only; phone check-ins follow ORBIT_3_SPEC §8.5.)*
- **The app adapts to my life.** The day boundary is 04:00 (late nights count as the previous day). Energy sets how much I plan. All times can be changed in Settings.
- **Copy voice:** warm, short, plain. Use the exact copy from the Figma frames. When writing new copy, match that tone.

---

## 2. Tech stack (decided)

- **Language and UI:** Kotlin, Jetpack Compose. Use Material 3 only as a base, **heavily customised**; it must never look like default Material:
  - no purple, no default TopAppBar;
  - no default ripple colour (use a soft umber ripple at ~8%);
  - no default FAB styling.
- **Structure:** single Activity, Navigation Compose with type-safe routes, edge-to-edge, dark status-bar icons on paper.
- **Data:**
  - Room (via KSP) for app data.
  - Preferences DataStore for settings.
  - Plain Kotlin repositories and a small manual DI `AppContainer`. No Hilt.
- **Scheduling:**
  - `AlarmManager.setWindow` (inexact, 10-minute windows) plus BroadcastReceivers for nudges. This needs no exact-alarm permission.
  - `NotificationCompat` with action buttons.
  - WorkManager only for periodic widget refresh and the Notion sync.
- **Widget:** Jetpack Glance.
- **Splash:** `androidx.core:core-splashscreen`.
- **Speech:** Android `SpeechRecognizer`, on-device when available.
- **Versions and identity:**
  - Use current stable versions of everything; check them against the Android Studio/AGP on this machine. Use a version catalog (`gradle/libs.versions.toml`).
  - Application ID `com.gurnoor.orbit`, app name **Orbit**.
  - minSdk 29, target/compile the latest stable SDK.
- **Fonts:** download and bundle in `res/font` (all free on Google Fonts):
  - **Fraunces** (Light, Regular)
  - **Instrument Sans** (Regular, Medium, SemiBold)
  - **Geist Mono** (Medium)
- **Tests:** JVM unit tests for the logic layer (day boundary, XP, levels, plan sizing, notification decisions).

Package layout:

```
com.gurnoor.orbit
  ui/theme        OrbitTheme, colors, type, spacing, shapes
  ui/components   StatusArea, OrbitNavBar, SectionHeader, TaskRow, HabitTile, OrbitButton, HeroCard, Chip, OrbitRing
  ui/screens      today, plan, winddown, reward, rhythms, dump, notes, settings, intro
  data            room entities, DAOs, repositories
  domain          pure Kotlin: DayClock, XpRules, PlanSizing, NudgePolicy, DropPicker
  notify          channels, scheduler, receivers
  widget          Glance widget
```

---

## 3. Design source

- **Figma:** https://www.figma.com/design/qnVdIo12tFyUCWLpYyPrJ4, page **"Orbit — App (Warm paper)"**. Ignore the "Archive · Dark fingerprint" page.
- **If the Figma MCP server is connected**, use it for every screen: call `get_screenshot` (and `get_variable_defs`) with fileKey `qnVdIo12tFyUCWLpYyPrJ4` and the node IDs below. Any code Figma generates is React/Tailwind reference only; translate it into Compose with this theme. **If Figma isn't connected**, this brief is complete enough to build from.

| # | Frame | Node ID |
|---|---|---|
| 01 | Today (home) | `4:2` |
| 02 | Plan tomorrow (evening, gentle) | `4:120` |
| 03 | Rhythms & treats | `5:123` |
| 04 | Brain dump | `5:285` |
| 05 | Gentle nudges (lock screen + widget) | `5:368` |
| 06 | Today — fresh start (nothing planned) | `25:357` |
| 07 | A little something (reveal) | `25:445` |
| 08 | Notes (kept thoughts) | `26:421` |
| 09 | Evening wind-down | `26:502` |
| — | Components | `2:19` |
| — | Foundations (token source of truth) | `16:426` |
| — | Rationale + manifesto | `5:426` |
| L1 | Close the day (evening, full scroll) — page "Orbit — Daily log" (`30:469`) | `33:472` |
| L2 | Good morning, sleep (full scroll) | `34:554` |
| L3 | Day sealed (moment) | `35:603` |
| L4 | Choose your anchors (full scroll) | `35:742` |
| — | Daily log spec board: principles, motion M1–M8, sleep score, auto-fill | `36:717` |
| — | Daily log components (icon set + Anchor tile) | `31:469` |
| — | Anchor tile component set (State=Empty/Done) | `31:555` |
| — | Calendar spec board: principles, parser examples, colour key, flow — page "Orbit — Calendar" (`42:476`) | `49:659` |
| C1 | Dump → "Add to your calendar?" sheet | `42:477` |
| C2 | Edit before adding | `47:602` |
| C3 | Plan tomorrow — "Your day" (full scroll) | `42:525` |
| C4 | Today — "Your day" (full scroll) | `42:579` |
| C5 | Settings → Calendar (full scroll) | `48:638` |
| C6 | Set up my week, next semester (full scroll) | `48:778` |
| — | Quick capture spec board: principles, flow, widget anatomy, motion QM1–QM5, edge states — page "Orbit — Quick capture" (`53:469`) | `57:892` |
| Q1 | Home screen — Dump widget (2×1) | `53:620` |
| Q2 | Listening (opens on tap) | `55:575` |
| Q3 | Saved — with calendar chip | `55:659` |
| Q4 | Type it instead (Aa, or nothing heard) | `55:750` |
| Q5 | Lock screen — Quick Settings tile | `56:802` |
| Q6 | Over the lock screen — saved, write-only | `56:937` |
| — | Quick capture components (widget `53:543`, quick tile `56:793`, icon/qc-*) | `53:470` |

**All text in the frames is sample data.** Real data replaces it at runtime. The sample content is still the reference for debug seed data (section 7.3).

---

## 4. Design system (implement as `OrbitTheme`, with zero hard-coded values in screens)

One theme only: **Warm paper** (light, off-white). There is no dark mode and no dynamic colour.

### 4.1 Colour tokens

| Token | Hex | Use |
|---|---|---|
| bg/base | `#FAF7F1` | screen paper |
| bg/card | `#FFFFFF` | cards |
| bg/card-raised | `#F2EDE4` | chips, inputs, neutral tags |
| line/hairline | `#E6DFD3` | dividers, dashed rest-day ring |
| text/primary | `#1C1A17` | main text |
| text/secondary | `#6B655C` | supporting text |
| text/muted | `#766F65` | placeholders, captions (AA on paper and white) |
| text/done | `#9C958A` | completed items only (with strikethrough) |
| text/on-powder | `#16302F` | text on powder hero |
| text/on-racing | `#1C1A17` | label on orange button (dark label = AA) |
| text/racing | `#C2410C` | rare emphasis text |
| text/powder | `#3E7A77` | links, selected chip text, active nav |
| accent/powder | `#A8C9C8` | the hero block, selected borders |
| accent/powder-wash | `#E3EEED` | selected chip fill, nav indicator |
| accent/racing | `#F45B0B` | the one CTA, ring progress, moon dot |
| accent/racing-wash | `#FDE6D8` | (rare) |
| accent/mist | `#6FA9A5` | ring track on hero (use at ~35% alpha) |
| mood/happy | `#3E7A77` | daily log mood (see DAILY_LOG_SPEC §3) |
| mood/calm | `#A8C9C8` | daily log mood |
| mood/okay | `#E6DFD3` | daily log mood |
| mood/sad | `#9C958A` | daily log mood (quiet umber, never red) |
| mood/drained | `#6B655C` | daily log mood (quiet umber, never red) |
| cal/lavender | `#7986CB` | Google event colour "1" — **bars and dots only** (CALENDAR_SPEC §3) |
| cal/sage | `#33B679` | Google event colour "2" — bars and dots only |
| cal/grape | `#8E24AA` | Google event colour "3" — bars and dots only |
| cal/banana | `#F6BF26` | Google event colour "5" — bars and dots only |
| cal/peacock | `#039BE5` | Google event colour "7" — bars and dots only |
| cal/graphite | `#616161` | Google event colour "8" — bars and dots only |
| cal/blueberry | `#3F51B5` | Google event colour "9" — bars and dots only |

**Colour discipline:**
- About **90% paper and umber, under 8% powder, around 2% orange**.
- **Exactly one solid powder hero block per screen.**
- **At most one orange element per screen.** It marks the next kind step, never a warning.
- **Cards are white on paper with no borders.** A border means **selected** (1dp accent/powder) and nothing else.
- Icons are always text/secondary, text/muted, text/powder or text/on-powder. Never any other colour.
- **`cal/*` tokens are for 3dp bars and 8–14dp dots only, never fills.** Tomato (red) is never offered; events from other apps keep their own colour bar.

### 4.2 Type

| Style | Font | Size/line-height | Notes |
|---|---|---|---|
| Display/xl | Fraunces Light | 72 / 110% | lock-screen clock |
| Title/lg | Fraunces Regular | 26 / 120% | greetings, screen titles |
| Title/md | Fraunces Regular | 22 / 120% | hero headlines |
| Title/sm | Fraunces Regular | 17 / 125% | hero kicker titles, quotes |
| Body/lg | Instrument Sans Regular | 16 / 139% | capture field |
| Body/emphasis | Instrument Sans SemiBold | 15 / 135% | card questions |
| Body/strong | Instrument Sans Medium | 14 / 135% | task titles |
| Body/md | Instrument Sans Regular | 14 / 139% | body |
| Caption | Instrument Sans Regular | 12 / 135% | meta |
| Label | Instrument Sans SemiBold | 12 / 129% | buttons, chips |
| Label/caps | Instrument Sans SemiBold | 11 / 129%, +8% tracking, UPPERCASE | kickers, section headers |
| Mono/num | Geist Mono Medium | 13 / 129% | XP, times, counts |

**Type usage:** serif for personal moments (name, dates, titles, the clock); sans for UI; mono for numbers.

### 4.3 Space and shape

- **Spacing:** 4, 8, 12, 16, 20, 24, 32, 40. Screen side padding is 24; the gap between sections is 18.
- **Radius:** sm 8 · md 12 (controls, chips) · lg 16 · xl 20 (cards, hero) · pill 999.
- **Target viewport:** 412×917 dp (a Pixel 7-class device).
- **Minimum touch target:** 48dp. The layout must survive font scale 1.3 without clipping.

### 4.4 Components (build once, reuse everywhere)

- **OrbitNavBar:** four tabs, Today / Plan / Log / Dump. White background, 84dp tall. The active tab gets an accent/powder-wash pill behind its icon, with a text/primary label. Inactive tabs are text/muted. Icons are 1.75 stroke line icons (Lucide-style: home, calendar-check, flame, pen).
- **SectionHeader:** a Label/caps title in text/secondary, plus an optional text/powder action on the right.
- **TaskRow:** a white card, radius xl, 64dp, containing:
  - a 22dp rounded checkbox (unchecked: 1.5dp text/muted stroke; checked: text/powder fill with a white check);
  - the title (Body/strong) and meta (Caption, secondary);
  - a neutral tag (card-raised fill, text/secondary, e.g. "P1").

  **Done state:** the title gets a strikethrough and text/done colour. Animate it over 240ms.
- **HabitTile:** a white card, radius xl, holding the name, schedule caption, seven week dots (done = accent/powder, empty = card-raised) and "12 this month" with a small flame icon in text/secondary.
- **OrbitButton:**
  - Primary: accent/racing fill, text/on-racing label, 56dp, radius md.
  - Secondary: white fill.
  - Calm: transparent, text/primary label.
- **HeroCard:** accent/powder fill, radius xl, 20dp padding, text/on-powder content.
- **Chip:** pill with card-raised fill and text/secondary. Selected: powder-wash fill, 1dp accent/powder border, text/powder.
- **OrbitRing:** drawn on a Canvas.
  - The track is accent/mist at ~35%; progress is accent/racing, starting at 12 o'clock.
  - A 14dp text/primary planet dot sits at the end of the arc.
  - A centred Fraunces count ("1/3") with a "done" caption below.
  - Progress animates over 400ms.
- **Motion:** 200–300ms, fast-out-slow-in, nothing bouncy except the reward moon. Add a light haptic tick when completing something.

---

## 5. Screens (build to match the Figma frames exactly; behaviour below)

### 01 · Today (`4:2`)
- **Header:** a Label/caps date ("SUN · 8 NOV") and "Morning/Afternoon/Evening, Singh" in Title/lg. The level badge on the right is a powder-wash circle showing "Lv7" in Fraunces; tapping it opens **Settings**.
- **Hero (the one powder block):**
  - OrbitRing showing today's plan progress (done / planned count).
  - "N planned days" (lifetime count, never resets) with a flame icon.
  - The line "You planned this last night. Three things, nothing more." (adapt the count).
  - Lifetime XP in mono, "Lv8 @ 1,500", and a progress bar.
- **"A little something" card:**
  - Before anything is done today: locked, with the copy "Finish any one thing and it opens."
  - After the first completion: shows **Open** (text/powder), which leads to screen 07.
  - Once opened: hidden for the rest of the day.
- **"Today's three · planned last night"** with an Edit action, then TaskRows. Tapping the checkbox completes the task; tapping the row opens a small edit sheet (title, note, move to tomorrow).
- Under the list, the line *"Running behind? Move anything to tomorrow — nothing is lost."* (Caption, secondary).
- **"Your day"** (replaces "Up next · calendar"; see CALENDAR_SPEC 6.5): "YOUR DAY · TODAY" + a timeline card with the now line. Hide this section if calendar access isn't granted.
- **If no plan exists for today** (day boundary 04:00), show screen 06 instead.

### 06 · Today — fresh start (`25:357`)
- **Hero:**
  - "FRESH START" kicker.
  - The headline "Nothing planned — and that's okay."
  - The body "Last night was a night off. Pick one small thing, or take today as it comes."
  - **Pick one thing** (orange; opens a one-item quick plan for *today*).
  - **Take it as it comes** (calm; dismisses the hero for the day and shows a simple list of open tasks).
- Below that: "Already on your calendar", "From your head · N thoughts" (dump items as TaskRows), and the caption "Your N planned days are still N. Nothing resets."

### 02 · Plan tomorrow (`4:120`) — the core ritual
> **Orbit 3:** Plan tomorrow and the wind-down reflection are replaced by the one evening flow (ORBIT_3_SPEC Part D, §7).

- **Full screen with no nav bar.** System back returns to the previous screen. It opens from the nav "Plan" tab, from the 20:00 notification, or from the widget.
- **Header:** a moon icon tile, "EVENING · ABOUT A MINUTE", and "Plan tomorrow".
- **Energy check-in card:** "How much energy for tomorrow?" with chips **Light / Steady / Full** (default: last choice). The caption changes per choice. `PlanSizing`:
  - Light = 1 slot ("Light days get one — and that still counts as a good day.")
  - Steady = 2 slots + 1 optional
  - Full = 3 slots
- **Step bar:** three 4dp segments and the text "STEP n OF 3 · EMPTY HEAD ✓ → CHOOSE UP TO 3 → DONE".
  - Step 1, empty head, is an inline capture field shown first ("Anything on your mind before you choose?"). It can be skipped with one tap.
- **Big 3 slots:** three tiles. Filled slots are powder-wash with a 1dp powder border and show a Fraunces number plus the title. Empty slots have a dashed hairline border and read "Optional" or "Pick one". Unused slots beyond the energy size are hidden.
- **"From Notion + your dump · N items":** candidate TaskRows made of unfinished tasks from earlier days (no "overdue" wording), untriaged dump items, and Notion items once that's connected. Tapping a candidate fills the next free slot; the selection shows only in the slots (rows show a checked box, no border).
- **"Your day"** (replaces the old calendar caption line; see CALENDAR_SPEC 6.4): "YOUR DAY · <WEEKDAY D MON>" + a timeline card with busy blocks, free gaps and dashed suggestions.
- **Sticky bottom:**
  - The orange **Set tomorrow** button with a "+50 XP" mono chip and an arrow.
  - Below it, the link "Not tonight — tomorrow morning works too" (Label, secondary). It cancels tonight's follow-up and closes the screen. No guilt.
- **On Set tomorrow:** save the `DayPlan` for tomorrow, award 50 XP once per day, cancel the 21:30 follow-up, schedule the 07:30 brief, and go to screen 09.

### 09 · Evening wind-down (`26:502`)
> **Orbit 3:** the wind-down no longer asks how today felt; that moved to step 1 of the evening flow (ORBIT_3_SPEC §7).

- "EVENING · ALL SET" / "Tomorrow is set. You can stop now."
- **Hero:** "TOMORROW'S THREE", a numbered list; empty slots read "Left open — room to breathe".
- **Reflection card:**
  - "How did today feel?" with chips **Heavy / Okay / Good**.
  - An optional one-line field: "One line about today, if you want…".
  - The caption "Only you see this. Skip it anytime."
  - Saving a reflection gives +10 XP.
- The line "Orbit stays quiet until 07:30." with a moon icon.
- The orange **Done for today** button (goes back to Today), and a **Change tomorrow** link (goes back to Plan).

### 07 · A little something (`25:445`)
- Opens once per day after the first completion.
- "A LITTLE SOMETHING" kicker.
- **Hero illustration:** the powder card with a dashed orbit ring, a white core showing "+40" in mono, and the orange moon. Animate the moon a quarter turn along the ring on entry (~600ms).
- The headline "You finished one thing. That's the day moving." and a line describing what came out.
- **`DropPicker`** (weighted random, seeded by date):
  - 50%: XP +20 to +60;
  - 20%: a treat costs 25% less this week;
  - 20%: **a note from past you** (a reflection line or a pinned note at least 7 days old; fall back to XP if none exist);
  - 10%: "Just this moment."
- Note card: a white card with the quote in Title/sm serif and "You wrote this · Sunday, 1 Nov" underneath.
- The orange **Back to today** button and the caption "What can show up here? XP, a treat, a note, or just this moment."

### 03 · Rhythms & treats (`5:123`) — now the "Week" view inside the Log tab (DAILY_LOG_SPEC §6.1)
- **Header:** "WEEK 45 · 19 CHECK-INS · 1 REST DAY" (positive counts only, never "x/y") and "Your rhythms". A **Rest day** outline chip (moon icon) marks today as a rest day, which covers all habits.
- **Week strip:** a white card with seven 30dp circles. Done days are accent/powder. A rest day is card-raised with a 1.5dp dashed hairline stroke. Today gets a 2dp text/powder ring. Future days are card-raised.
- **Habit grid:** two columns of HabitTiles. Tap a tile to check in today (+15 XP); long-press to edit. The stat is "N this month", never a streak.
- **"Intentions & treats" header, then the hero (the one powder block):**
  - "This week: plan most evenings  4/5" with a dark powder progress bar.
  - The copy "One more and movie night is yours. If it doesn't happen, nothing is lost — next week starts fresh."
  - Intentions are weekly, user-set, and carry no penalty.
- **Treats list:** a white card with rows (icon, name, mono "500 XP" cost chip). Treats are set by me; redeeming one spends from *spendable* XP. Lifetime XP and level never go down.

### 04 · Brain dump (`5:285`)
- "BRAIN DUMP" / "Empty your head".
- **Capture card** (white, 1dp powder border while focused):
  - The placeholder "What's on your mind? Type it, or hold the mic and talk. No need to sort it."
  - Tag chips #todo, #idea, #worry.
  - A powder mic button. Hold to talk via SpeechRecognizer; the result fills the field.
  - Enter saves.
- A powder-wash note: "Sort later. Orbit brings these up during your evening plan."
- **"Inbox · N thoughts"** with a **Sort now** action.
  - Expanded item: text, time and tag, plus three actions: **→ Tomorrow** (becomes a Plan candidate), **→ Task** (unscheduled task), **→ Note** (moves to Notes).
  - Collapsed items: text and meta only.
- A small link at the top right or bottom: "Kept notes · N →", which opens screen 08.
- *(Orbit 3: the drawer adds **Phone** after Kept notes; Commitments and Decisions follow in 3.1.)*
- Quick capture from the home screen widget, the Quick Settings tile and app shortcuts — see QUICK_CAPTURE_SPEC.

### 08 · Notes (`26:421`) — under the Dump tab
- "NOTES · N KEPT" / "Kept thoughts".
- A search field (white, radius md).
- Filter chips: All / Ideas / Projects / Journal.
- A **Pinned** section and a **Recent** section of note cards (title in Body/strong, a two-line snippet, meta like "#idea · from dump · 2 days ago").
- An orange 56dp circular **+** button floating above the nav bar for a new note.
- The note editor is a full screen: title in Title/md, plain text body, a tag chip, a pin toggle, and autosave.

### 05 · Notifications + widget (`5:368`)
Android draws notifications, so the frame defines only **copy, actions, timing and channel**.

| When | Condition | Title / body | Actions |
|---|---|---|---|
| 20:00 (settable) | tomorrow not planned | "Ready to set up tomorrow?" / "About a minute, whenever you're ready tonight." | Plan now · Not tonight |
| 21:30 (settable, once) | still not planned, the first one not dismissed, no "Not tonight" | "Still want to plan?" / "If tonight's not the night, tomorrow morning works too. Your list will wait." | Plan now |
| 07:30 (settable) | a plan exists for today | "Today's three are ready" / "<t1> · <t2> · <t3>. Start wherever feels easiest." | (tap opens Today) |

Notification rules (encode them in `NudgePolicy`, a pure function, with unit tests):
- Nothing fires during quiet hours (22:00–07:30 by default).
- At most two notifications per evening.
- No morning notification when nothing was planned; the fresh-start screen handles that in the app.
- Small icon: the monochrome mark. Accent colour: `#3E7A77`.

**Channels:**
- "Evening plan": default importance.
- "Morning brief": low importance, silent.

**Scheduling:**
- Reschedule on `BOOT_COMPLETED`, `TIME_SET`, `TIMEZONE_CHANGED` and `MY_PACKAGE_REPLACED`.
- Ask for `POST_NOTIFICATIONS` during first-run onboarding, with a calm one-screen explanation.

**Widget (Glance, 4×2):**
- A white rounded card holding a small OrbitRing (today's progress), "N planned days" in Fraunces, "Next: <next task or event> · 14:00", and after 18:00 if unplanned, "Evening plan, whenever you're ready" (secondary).
- Tap opens Today; the evening line opens Plan.
- Refresh on data changes and every 30 minutes.

### Settings (no Figma frame; build in the same language)
Opens from the level badge. Contents:
- Name.
- Evening nudge time, follow-up on/off and time, morning brief time.
- Quiet hours.
- Day starts at (default 04:00).
- Calendars to show.
- Notion token + database ID, with a "Test connection" button.
- Treats editor.
- Quick capture (QUICK_CAPTURE_SPEC 6.9): "Add Dump to Quick Settings", mic status, speech language, "Use on-device speech when available", speech engine.
- In debug builds only: a **Debug** section with:
  - "Fire evening nudge now";
  - "Fire follow-up";
  - "Fire morning brief";
  - "Simulate next day";
  - "Seed sample data";
  - "Clear data".

### Empty states (real first run starts empty)
Every empty state is one calm sentence, not an illustration dump:
- Today with no tasks: "A quiet day. Add something if you want to."
- Inbox: "Nothing on your mind right now. Nice."
- Notes: "Notes you keep from your dump will live here."

---

## 6. Brand: logo, launcher icon, splash and intro

### 6.1 The mark (already designed; use it exactly)
A powder planet (`#A8C9C8`) with a thin umber orbit (`#1C1A17`, 2.2 stroke) tilted −20°. The orbit passes *behind* the planet at the top and *in front* of it at the bottom (a paper-coloured knockout under the front stroke), with one racing-orange moon (`#F45B0B`) sitting on the orbit in a paper halo. Everything is on the 108-unit adaptive-icon grid, inside the 66-unit safe zone.

Files in `brand/`:
- `orbit-mark.svg`: master mark.
- `orbit-icon.svg` and `orbit-icon-512.png`: preview icon.
- `android/ic_launcher_foreground.xml` → `res/drawable/`
- `android/ic_launcher_monochrome.xml` → `res/drawable/` (themed icon layer; also use it as the notification small icon, saved as a copy named `ic_stat_orbit.xml`)
- `android/ic_launcher.xml` → `res/mipmap-anydpi-v26/ic_launcher.xml` **and** `ic_launcher_round.xml`
- `android/ic_launcher_background.xml` → `res/values/`
- `android/avd_orbit_splash.xml` → `res/drawable/` (animated splash icon, ~800 ms: the planet settles, the orbit draws around it, the moon pops in)

Delete the default Android Studio launcher icons, including the mipmap PNGs and the default `ic_launcher_foreground`/`background`.

**Wordmark:** "Orbit" set in Fraunces Light, text/primary, with slight negative tracking (−1%). There is no separate wordmark file; render it with the bundled font.

### 6.2 Startup sequence (premium, but fast: under 1.8s total)
1. **System splash** (Android 12+ SplashScreen API via core-splashscreen):
   - `Theme.Orbit.Starting` (parent `Theme.SplashScreen`).
   - `windowSplashScreenBackground` = `#FAF7F1`.
   - `windowSplashScreenAnimatedIcon` = `@drawable/avd_orbit_splash`.
   - `windowSplashScreenAnimationDuration` = 800.
   - `postSplashScreenTheme` = `Theme.Orbit`.
   - Call `installSplashScreen()` before `super.onCreate`. Use `setKeepOnScreenCondition` only until Room is opened and the start route (Today vs fresh start) is resolved, capped at 800 ms.
2. **Handoff without a jump:** in `setOnExitAnimationListener`, read the splash icon view's on-screen bounds and draw the **same mark at the same size and position** in a Compose `IntroOverlay`. Remove the system splash view on the first overlay frame.
3. **Intro (Compose):**
   - The mark rises 56dp and scales to 0.72 (360 ms, fast-out-slow-in).
   - Then "Orbit" fades in and rises 8dp below it (Fraunces Light 44sp, 300 ms).
   - Then the tagline "A little more life, a little less chaos." follows 120 ms later (Instrument Sans 15, text/secondary).
   - Hold for 450 ms, then crossfade the overlay into the start screen (250 ms).
   - Paper background throughout.
4. **When to skip the intro** and go straight to the destination after the system splash:
   - on a launch from a notification or widget (deep link);
   - when the system animator scale is 0;
   - when the intro has played before. It is for the first launch only; after that the mark fades into the day (160 ms). *(Was "in the last 3 hours": the intro was three times longer than the start itself.)*

   **Tapping anywhere also skips it.**
5. Android 10–11 shows the compat static icon. That's fine.
6. Note: the animated splash icon only plays when the app is launched **from the launcher**, not from Android Studio's Run button. Verify it that way.

### 6.3 Fallback copies of the brand files (use only if `brand/` is missing)

`orbit-mark.svg`
```xml
<svg xmlns="http://www.w3.org/2000/svg" width="108" height="108" viewBox="0 0 108 108">
  <g transform="rotate(-20 54 54)">
    <path d="M23 54 A31 11 0 0 1 85 54" fill="none" stroke="#1C1A17" stroke-width="2.2" stroke-linecap="round"/>
    <circle cx="54" cy="54" r="15" fill="#A8C9C8"/>
    <path d="M73.09 62.67 A31 11 0 0 1 34.91 62.67" fill="none" stroke="#FAF7F1" stroke-width="4.6"/>
    <path d="M85 54 A31 11 0 0 1 23 54" fill="none" stroke="#1C1A17" stroke-width="2.2" stroke-linecap="round"/>
    <circle cx="79.39" cy="60.31" r="5.6" fill="#FAF7F1"/>
    <circle cx="79.39" cy="60.31" r="4.2" fill="#F45B0B"/>
  </g>
</svg>
```

`res/drawable/ic_launcher_foreground.xml`
```xml
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">
    <group android:rotation="-20" android:pivotX="54" android:pivotY="54">
        <path android:pathData="M23,54 A31,11 0 0,1 85,54" android:strokeColor="#1C1A17" android:strokeWidth="2.2" android:strokeLineCap="round"/>
        <path android:pathData="M39,54 a15,15 0 1,0 30,0 a15,15 0 1,0 -30,0" android:fillColor="#A8C9C8"/>
        <path android:pathData="M73.09,62.67 A31,11 0 0,1 34.91,62.67" android:strokeColor="#FAF7F1" android:strokeWidth="4.6"/>
        <path android:pathData="M85,54 A31,11 0 0,1 23,54" android:strokeColor="#1C1A17" android:strokeWidth="2.2" android:strokeLineCap="round"/>
        <path android:pathData="M73.79,60.31 a5.6,5.6 0 1,0 11.2,0 a5.6,5.6 0 1,0 -11.2,0" android:fillColor="#FAF7F1"/>
        <path android:pathData="M75.19,60.31 a4.2,4.2 0 1,0 8.4,0 a4.2,4.2 0 1,0 -8.4,0" android:fillColor="#F45B0B"/>
    </group>
</vector>
```

`res/drawable/ic_launcher_monochrome.xml`
```xml
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">
    <group android:rotation="-20" android:pivotX="54" android:pivotY="54">
        <path android:pathData="M23,54 A31,11 0 0,1 85,54" android:strokeColor="#FF000000" android:strokeWidth="2.4" android:strokeLineCap="round"/>
        <path android:pathData="M39,54 a15,15 0 1,0 30,0 a15,15 0 1,0 -30,0" android:fillColor="#FF000000"/>
        <path android:pathData="M85,54 A31,11 0 0,1 69.5,63.53" android:strokeColor="#FF000000" android:strokeWidth="2.4" android:strokeLineCap="round"/>
        <path android:pathData="M38.5,63.53 A31,11 0 0,1 23,54" android:strokeColor="#FF000000" android:strokeWidth="2.4" android:strokeLineCap="round"/>
        <path android:pathData="M75.19,60.31 a4.2,4.2 0 1,0 8.4,0 a4.2,4.2 0 1,0 -8.4,0" android:fillColor="#FF000000"/>
    </group>
</vector>
```

`res/mipmap-anydpi-v26/ic_launcher.xml` (and an identical `ic_launcher_round.xml`)
```xml
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@color/ic_launcher_background"/>
    <foreground android:drawable="@drawable/ic_launcher_foreground"/>
    <monochrome android:drawable="@drawable/ic_launcher_monochrome"/>
</adaptive-icon>
```

`res/values/ic_launcher_background.xml`: `<color name="ic_launcher_background">#FAF7F1</color>`

`res/drawable/avd_orbit_splash.xml`: build an `animated-vector` around the foreground vector above:
- name the paths `orbitBack`, `knockout` and `orbitFront`, and wrap the planet in a group `core` and the moon in a group `moon` (pivoted at its centre);
- start the trims at 0, the core at scale 0.82 with fillAlpha 0, and the moon at scale 0;
- animate:
  - core fillAlpha 0→1 (320 ms) and scale →1 (420 ms);
  - orbitBack trimPathEnd 0→1 (offset 160, 300 ms);
  - knockout trimPathEnd 0→1 (offset 520, 200 ms);
  - orbitFront trimPathEnd 0→1 (offset 460, 300 ms);
  - moon scale 0→1 (offset 640, 200 ms, overshoot).

---

## 7. Data and logic

### 7.1 Room entities (adjust names as needed, keep the semantics)
- `Task(id, title, note, source[MANUAL|DUMP|NOTION|CALENDAR], externalId?, priority 1–3, dueAt?, plannedFor: LocalDate?, slot: Int?, status[OPEN|DONE], completedAt?, createdAt)`
- `DumpItem(id, text, tag[TODO|IDEA|WORRY|NONE], createdAt, triagedTo[NONE|TOMORROW|TASK|NOTE])`
- `Note(id, title, body, tag[IDEA|PROJECT|JOURNAL|NONE], pinned, fromDump, createdAt, updatedAt)`
- `Habit(id, name, scheduleCaption, daysMask?, order, archived)` and `HabitCheck(habitId, date)`
- `RestDay(date)`
- `DayPlan(date, energy[LIGHT|STEADY|FULL], setAt?, skippedAt?, feeling[HEAVY|OKAY|GOOD]?, reflection?)`
- `XpEvent(id, amount > 0 (enforced), reason, at)`. Lifetime XP = the sum of these. Spendable XP = lifetime minus redemptions.
- `Treat(id, name, icon, cost)`, `TreatRedemption(id, treatId, cost, at)`
- `Intention(weekStart, text, target, rewardTreatId?)`
- `DropEvent(date, kind, payload, openedAt?)`

### 7.2 Domain rules (pure Kotlin, unit tested)
- **`DayClock`:** "today" = local date of (now − dayStartOffset); the default offset is 4h.
- **Planned days:** the count of `DayPlan.setAt != null`. It never decreases.
- **`PlanSizing`:** Light → 1, Steady → 2 + 1 optional, Full → 3.
- **XP awards:**
  - ~~Big 3 task done +30, any other task +10;~~ **Orbit 3:** by size, whatever the slot: Quick +10, Medium +20, Deep +40 (ORBIT_3_SPEC §4.4). Awards already earned never change;
  - plan set +50 (once per day);
  - habit check-in +15;
  - reflection +10;
  - drop: as rolled.
- **XP is never negative.** Un-completing a task removes its award event, and that is the only removal.
- **Levels:** the threshold for level L is `25·L·(L−0.5)`, which makes Lv8 = 1,500 and puts 1,240 at Lv7, matching the mockups.
- **Rollover:** at the day boundary, open tasks from earlier days keep their data, but `plannedFor` is cleared, so they appear as Plan candidates with the meta "from earlier". They are never labelled overdue.
- **`NudgePolicy`:** given now, settings and today's/tomorrow's plan state, return which notification (if any) to show and the next alarm time.

### 7.3 Seed data (debug only)
Recreate the Figma sample content so screenshots can be compared side by side:
- Tasks: "Read chapter 4", "Fix login page", "Codeforces — 2 Div2 C problems" (done).
- Habits: Codeforces, Gym, Read 20 pages, Phone down 1 AM.
- Treats: Gaming hour 500, Favourite meal out 800.
- The dump items and notes shown in frames 04 and 08.
- 23 planned days and 1,240 XP.

Release builds start empty.

---

## 8. Integrations
- **Calendar:** read **and write** through `CalendarContract` with `READ_CALENDAR` + `WRITE_CALENDAR`. This needs no OAuth: the Google Calendar events already synced to the phone are enough. Let me pick which calendars count in Settings. Orbit writes **only to the Orbit calendar, and only on a tap I made** (CALENDAR_SPEC).
- **Notion:** internal integration token + database ID entered in Settings and stored in DataStore, never in the repo. A WorkManager job pulls open items (title, due date, priority if present) every 6 hours and on opening Plan. They show up as Plan candidates with source NOTION. Read-only for now. If the token is missing or invalid, fail quietly with a single Settings hint, never an error dialog.

---

## 9. Quality bar
- **Tokens only:** no hard-coded colours, dp or sp values in screen code. Everything comes from `OrbitTheme`.
- **Previews:** each screen and component has `@Preview`s at 412×917 with seed data.
- **Copy:** all user-facing copy lives in `strings.xml`, so I can tweak the tone in one place.
- **Accessibility:**
  - content descriptions on icon buttons;
  - 48dp minimum touch targets;
  - text/muted is the faintest colour allowed for readable text.
- **Performance:**
  - cold start to first frame stays fast (no work on the main thread at startup);
  - Room queries are exposed as Flows;
  - no jank in list scroll.
- **Network:** no network calls except Notion and the Codeforces public API (`user.status`, `contest.list`). No analytics, no crash SDKs.
  - The system speech service may use the network when on-device recognition isn't available; Orbit itself makes no new network calls.

## 10. Never do
- Dark theme, dynamic colour, purple or any off-palette colour.
- Streaks, freeze tokens, penalties, negative XP, countdown timers, "overdue", "at risk", red, unread badges, confetti.
- More than one orange element or more than one powder hero per screen.
- Borders on cards (except selected state).
- More than two notifications per evening, or anything during quiet hours. *(Orbit 3: this covers plan nudges; phone check-ins follow ORBIT_3_SPEC §8.5, including one silent check-in a night.)*
- Exact-alarm permission, foreground services, full-screen intents. *(Orbit 3: exact alarms are allowed for the phone check-in only. Still no foreground services.)*
- A lock-screen route to anything except adding a thought.
- Blocking dialogs for permissions without a calm explanation first.

---

## 11. Milestones (in order; commit after each)

**M0 · Foundation**
- Project setup, version catalog, fonts, `OrbitTheme`, all components with previews.
- Brand assets wired: launcher icon (themed icon works), splash, intro.
- **Done when:** the launcher shows the Orbit icon; launching from the launcher plays splash → intro → a placeholder Today; a component gallery preview matches Figma `2:19`.

**M1 · The evening ritual (most important)**
- Room setup, `DayClock`, `PlanSizing`, `NudgePolicy`.
- Plan tomorrow (02), Evening wind-down (09).
- 20:00 / 21:30 / 07:30 notifications with actions, reboot handling, onboarding for the permission.
- Settings with notification times and the debug panel.
- **Done when:**
  - debug "Fire evening nudge" shows the notification;
  - **Not tonight** suppresses the follow-up;
  - **Set tomorrow** saves the plan, awards XP once and lands on 09;
  - the unit tests for the policies pass.

**M2 · Today**
- Today (01), Fresh start (06), A little something (07), XP and levels, completion animation, task edit sheet, rollover.
- **Done when:** "Simulate next day" with no plan shows 06; completing the first task unlocks 07 exactly once.

**M3 · Brain dump + Notes**
- 04 and 08 with capture, voice, triage and the note editor; dump items feed Plan candidates.

**M4 · Rhythms & treats**
- 03 with check-ins, rest days, intentions and treat redemption (spendable vs lifetime XP).

**M5 · Widget**
- The Glance widget per frame 05.

**M6 · Calendar**
- Calendar read and the calendar sections on 01, 02 and 06.

**M7 · Notion**
- Notion pull into Plan candidates.

**Final pass:**
1. Screenshot every screen with seed data next to its Figma frame.
2. List and fix any drift.
3. Run the full test suite.
4. Write a short `README.md` (what Orbit is, how to build, where the spec lives).

---

## 12. Build, run and verify loop

```bash
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.gurnoor.orbit/.MainActivity
adb exec-out screencap -p > screenshots/<milestone>-<screen>.png   # keep these, compare to Figma
adb logcat -s Orbit:*                                               # log under the tag "Orbit"
./gradlew testDebugUnitTest
```

Use an emulator with a Pixel 7-class profile (412 dp wide) if no phone is connected. To test notifications quickly, use the debug panel instead of waiting for 20:00. To test the boot receiver, run `adb reboot` on the emulator.

---

## 13. `CLAUDE.md` to create at the repo root

```markdown
# Orbit — personal Android app (Kotlin + Compose)

Full spec: docs/ORBIT_SPEC.md (read §1 and §4 before any UI work). Figma: https://www.figma.com/design/qnVdIo12tFyUCWLpYyPrJ4 (node IDs in spec §3).

## The one rule
Never make the user feel unproductive. No streak resets, penalties, negative XP, countdowns, "overdue"/"at risk", red, badges or confetti. Missed task = moves on quietly. Rest day = part of the rhythm. Max 2 notifications per evening, quiet 22:00–07:30, every nudge has "Not tonight". Day boundary 04:00.

## Design rules
Warm paper only (no dark mode, no dynamic color). ~90% paper/umber, <8% powder, ~2% orange. One powder hero per screen, at most one orange element. White cards on paper, no borders (border = selected). Serif (Fraunces) for personal moments, Instrument Sans for UI, Geist Mono for numbers. All values come from OrbitTheme; never hard-code colors/dp/sp in screens. Copy lives in strings.xml.

## Commands
./gradlew assembleDebug · adb install -r app/build/outputs/apk/debug/app-debug.apk · ./gradlew testDebugUnitTest · adb exec-out screencap -p > screenshots/x.png

## Workflow
After each screen: build → install → screenshot → compare with the Figma frame → fix drift. Domain logic (DayClock, PlanSizing, NudgePolicy, XpRules, DropPicker) is pure Kotlin with unit tests. Commit per milestone.
```
