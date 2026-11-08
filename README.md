<p align="center">
  <img src="docs/readme/banner.png" alt="Orbit — A little more life, a little less chaos." width="100%">
</p>

<p align="center">
  <i>You have enough on your mind. Let this app take care of the rest.</i><br>
  <b>Your reminders. Your thoughts. Your plans. Your progress.</b><br>
  One space. Your pace. Your life.
</p>

<p align="center">
  <a href="#a-day-with-orbit">A day with Orbit</a> ·
  <a href="#features">Features</a> ·
  <a href="#xp-and-levels">XP</a> ·
  <a href="#design-system">Design</a> ·
  <a href="#architecture">Architecture</a> ·
  <a href="#build-and-run">Build</a> ·
  <a href="#status">Status</a>
</p>

---

Orbit is a personal Android app: one calm place for reminders, thoughts, plans and progress. It replaces Notion, Google Calendar and paper notes. It's built for one phone and isn't for release.

> [!IMPORTANT]
> **The one rule: Orbit never makes you feel unproductive.**
> It exists to protect you from burnout, not to become another source of pressure.

| | |
|---|---|
| **Nothing resets** | Planned days, check-ins and lifetime XP only go up. No streaks to break, no freeze tokens. |
| **Missed is fine** | An unfinished task quietly becomes a candidate for tomorrow. Never "overdue", never red. |
| **Rest days count** | Mark a rest day and it shows as part of your rhythm, not a gap. |
| **Two nudges, max** | One at 20:00, one follow-up at 21:30, then silence from 22:00 to 07:30. Every nudge has a "Not tonight". |
| **The app adapts to you** | The day starts at 04:00, so late nights count as yesterday. Your energy decides how much you plan. |

▶ **Watch the 3-minute walkthrough:** [`docs/Orbit-walkthrough.mp4`](docs/Orbit-walkthrough.mp4)

---

## A day with Orbit

<p align="center"><img src="docs/readme/day.png" alt="A day with Orbit: morning, today, brain dump, close the day, plan tomorrow, quiet" width="100%"></p>

Two small rituals hold the day together: **close the day** (about 30 seconds) and **plan tomorrow** (about a minute). Everything else is there when you need it. Skip either one on any night, and nothing is lost.

---

## Features

### 🌅 Good morning: confirm your sleep
<img align="right" src="docs/readme/morning.png" width="46%" alt="Sleep dial and sleep score">

**Log → Morning** · about 10 seconds

- Orbit **guesses your bed and wake times** from Health Connect, or from when your phone went quiet.
- **Drag either handle** on the 24h dial, or tap a pill, to fix it. Any touch confirms.
- **Sleep score (0–100)** = duration + consistency + timing, measured against *your own* 7-night average. The labels are Great, Solid, Okay and Light, never "bad".
- **Tonight tip:** one bedtime idea. It's text only and never becomes a reminder.

<br clear="right">

### ☀️ Today: just three things
<img align="right" src="docs/readme/today.png" width="58%" alt="Today, A little something, Fresh start">

**Today tab**

- **The ring** shows the plan you set last night (1/3, 2/3…).
- **Tick a box** to finish a task: +30 XP for your three, +10 for anything else.
- **Tap a row** to edit it or move it to tomorrow. *"Running behind? Move anything to tomorrow — nothing is lost."*
- **A little something:** your first finished task opens a daily surprise. It can be XP, a treat 25% cheaper this week, a note from past you, or just the moment.
- **Fresh start:** if you didn't plan, you get *"Nothing planned — and that's okay."* Then either pick one thing, or take the day as it comes.

<br clear="right">

### 🧠 Brain dump, then kept notes
<img align="right" src="docs/readme/dump.png" width="46%" alt="Brain dump and kept notes">

**Dump tab** · any time

- **Type, or hold the mic and talk.** Tag it `#todo`, `#idea` or `#worry` if you like. There's no need to sort.
- **Sort later:** send each thought **→ Tomorrow**, **→ Task** or **→ Note**. Anything left over shows up in your evening plan.
- **Kept notes** have search, filters (Ideas / Projects / Journal) and pins, plus an editor that saves as you type.

<br clear="right">

### 🌙 Close the day, and watch it become a star
<img align="right" src="docs/readme/close.png" width="58%" alt="Close the day, mood, day sealed">

**Log → Evening** · from 17:00, about 30 seconds

- **Anchors fill themselves in.** Codeforces counts your accepted problems through its public API, and "Plan tomorrow" ticks itself once you plan. Tap the rest, or don't.
- **Mood:** one tap on an orb. Optional "what shaped it?" chips and a one-liner appear after you pick.
- **Seal the day** (+10 XP) drops today's star into your month sky. Everything saves on every tap anyway, and you can undo until 04:00.
- Unlogged days are soft outlines. Nothing is "missing".

<br clear="right">

### 🗓️ Plan tomorrow: the core ritual
<img align="right" src="docs/readme/plan.png" width="46%" alt="Plan tomorrow and evening wind-down">

**Plan tab**, the 20:00 nudge or the widget · about a minute

1. **Energy check:** Light = 1 slot, Steady = 2 + 1 optional, Full = 3.
2. **Empty your head** in the capture box first, or skip it.
3. **Tap candidates** to fill the slots: leftovers from earlier days, dump items, Notion.
4. **Set tomorrow** (+50 XP) and land on the wind-down: *"Tomorrow is set. You can stop now."*

Not tonight? One tap, and the 21:30 follow-up is cancelled. No guilt.

<br clear="right">

### 🔔 Gentle nudges + home widget
<img align="right" src="docs/readme/nudges.png" width="46%" alt="Notifications and the widget">

| When | What | Only if |
|---|---|---|
| **20:00** | "Ready to set up tomorrow?" · *Plan now · Not tonight* | tomorrow isn't planned |
| **21:30** | "Still want to plan?" (once) | you didn't say Not tonight |
| **07:30** | "Today's three are ready" · *Log sleep* | you planned |

All times can be changed in Settings. Notifications reschedule after a reboot or a time change, and nothing fires during quiet hours.

The **4×2 Glance widget** shows your ring, planned days and what's next. Tap it to open Today; tap the evening line to open Plan.

<br clear="right">

### 🌿 Rhythms, rest days and treats
<img align="right" src="docs/readme/rhythms.png" width="46%" alt="Rhythms and treats">

**Log → Week**

- **Tap a habit tile** to check in (+15 XP); long-press it to edit. It counts "N this month", never a streak.
- **Rest day** marks today as rest for every habit. It shows as a dashed circle in the week strip.
- **Weekly intention**, e.g. "plan most evenings 4/5", with a treat attached and no penalty.
- **Treats you set yourself** are paid for with *spendable* XP. Your level and lifetime XP never drop.

<br clear="right">

### ⚓ Choose your anchors
<img align="right" src="docs/readme/anchors.png" width="24%" alt="Choose your anchors">

**Log → Edit anchors** · set up once

- The defaults are Codeforces 3 problems, Meditate 5 min, Plan tomorrow and Read 10 pages.
- Add more from the **ideas** list (Body / Mind / Work & study / People). Drag to reorder, swipe to remove; history is kept.
- **Auto anchors** read from Codeforces, Health Connect steps, screen time or a calendar focus block. If you decline a permission, the anchor still works as a tap.
- 3 to 5 anchors tends to stick. Orbit says so gently, and never blocks you.

<br clear="right">

### 🧭 Getting around + Settings
<img align="right" src="docs/readme/settings.png" width="46%" alt="Side menu and settings">

- The **side menu** (top-left on every screen) jumps anywhere. A single Back always returns to Today.
- **Settings** opens from the menu or the level badge, and covers:
  - your name;
  - nudge times and the follow-up;
  - quiet hours;
  - when your day starts (04:00);
  - which calendars to show;
  - a Notion token for read-only plan candidates;
  - the treats editor.
- **Debug builds** also have a Debug panel: fire each nudge now, simulate the next day, seed the sample data, or clear everything.

<br clear="right">

---

## XP and levels

<p align="center"><img src="docs/readme/xp.png" alt="XP awards table" width="70%"></p>

The level threshold is `25 · L · (L − 0.5)`, so Lv8 starts at 1,500 XP. XP is never negative: the only removal is un-completing a task, which deletes that task's own award.

---

## Design system

**Warm paper, calm.** It's hand-crafted and premium, never generic Material. There's one theme, with no dark mode and no dynamic colour.

| Rule | |
|---|---|
| **Palette mix** | ~90% paper and umber · <8% powder blue · ~2% racing orange |
| **Per screen** | Exactly one solid powder hero, and at most one orange element (the next kind step, never a warning) |
| **Cards** | White on paper, no borders. A border means *selected*. |
| **Type** | **Fraunces** serif for personal moments · **Instrument Sans** for UI · **Geist Mono** for numbers |
| **Motion** | 200–450 ms, fast-out-slow-in, light haptics. No confetti. Respects "animations off". |

| Token | Hex | | Token | Hex |
|---|---|---|---|---|
| `bg/base` | ![](https://placehold.co/14x14/FAF7F1/FAF7F1.png) `#FAF7F1` | | `accent/powder` | ![](https://placehold.co/14x14/A8C9C8/A8C9C8.png) `#A8C9C8` |
| `bg/card` | ![](https://placehold.co/14x14/FFFFFF/FFFFFF.png) `#FFFFFF` | | `accent/powder-wash` | ![](https://placehold.co/14x14/E3EEED/E3EEED.png) `#E3EEED` |
| `text/primary` | ![](https://placehold.co/14x14/1C1A17/1C1A17.png) `#1C1A17` | | `text/powder` | ![](https://placehold.co/14x14/3E7A77/3E7A77.png) `#3E7A77` |
| `text/secondary` | ![](https://placehold.co/14x14/6B655C/6B655C.png) `#6B655C` | | `accent/racing` | ![](https://placehold.co/14x14/F45B0B/F45B0B.png) `#F45B0B` |

Every value lives in `OrbitTheme`. Screens never hard-code colours, dp or sp, and all copy is in `strings.xml`. The full token list is in [`docs/ORBIT_SPEC.md` §4](docs/ORBIT_SPEC.md) and in [Figma](https://www.figma.com/design/qnVdIo12tFyUCWLpYyPrJ4).

**The mark:** a powder planet, a thin umber orbit tilted −20° and one orange moon. It drives the adaptive and themed launcher icon, the animated splash, and a seamless splash → intro handoff that takes under 1.8 s and can be skipped.

---

## Architecture

| Layer | Choice |
|---|---|
| **UI** | Kotlin · Jetpack Compose on a heavily customised Material 3 base · single activity · type-safe Navigation Compose |
| **Data** | Room (KSP, with migration tests) · Preferences DataStore · plain repositories with a manual `AppContainer` (no Hilt) |
| **Scheduling** | `AlarmManager.setWindow` + receivers (no exact-alarm permission) · WorkManager for the widget, Notion and Codeforces |
| **Platform** | Glance widget · core-splashscreen · on-device `SpeechRecognizer` · Health Connect (read-only) · `CalendarContract` |
| **Targets** | minSdk 29 (Android 10) · compile/target SDK 37 · AGP 9.5 · Kotlin 2.4 |

```
app/src/main/java/com/gurnoor/orbit
├── domain/        pure Kotlin rules, unit tested
│                  DayClock · PlanSizing · XpRules · NudgePolicy · DropPicker
│                  SleepScore · SleepGuesser · TonightTip · DialMath
│                  AnchorStatus · AutoRules · CodeforcesCounter · LogRules
├── data/          Room entities + DAOs, repositories, settings,
│                  calendar, Notion, Health Connect, auto-anchor sync, seed data
├── notify/        channels, NudgeEngine scheduler, boot/time receivers
├── widget/        Glance home-screen widget
└── ui/
    ├── theme/       OrbitTheme: colours, type, spacing, shapes
    ├── components/  NavBar, TaskRow, HabitTile, AnchorTile, OrbitRing,
    │                DayRing, MoodOrbs, SkyStrip, MonthSky, SleepDial…
    └── screens/     today · plan · winddown · reveal · dump · notes
                     log · rhythms · settings · onboarding · intro
```

**How a few things work:**
- **Day boundary:** "today" is the local date of *now − 4 h*, so 03:59 still belongs to yesterday.
- **Sleep score:** `45 × min(asleep / 7h30, 1) + 30 × consistency + 25 × timing`. Bedtimes are compared circularly around midnight.
- **Auto anchors only ever add:** `value = max(manual, auto)`. "Undo for today" overrides auto for the rest of the day.
- **Nudges:** `NudgePolicy` is a pure function from (now, settings, plan state) to (what to show, next alarm).

The design notes for the trickier parts are in [`docs/notes/`](docs/notes): nudge scheduling, the splash handoff, the day boundary, sleep guessing, the dial maths and anchor merging.

---

## Build and run

You need Android Studio (it supplies the JDK) and Android SDK 37.

```bash
./gradlew testDebugUnitTest                                   # domain unit tests
./gradlew assembleDev                                         # side-by-side dev build
adb install -r app/build/outputs/apk/dev/app-dev.apk          # installs com.gurnoor.orbit.dev
adb shell monkey -p com.gurnoor.orbit.dev -c android.intent.category.LAUNCHER 1
```

> [!WARNING]
> `com.gurnoor.orbit` on the phone holds **real, daily-use data**. Test only in the **dev** build (`com.gurnoor.orbit.dev`, separate data): no seeding, clearing or `pm clear` on the real app. To update the real app, run `./gradlew assembleDebug` and then `adb install -r app/build/outputs/apk/debug/app-debug.apk`.

The animated splash plays only when the app is launched from the launcher (or via `monkey`), not from Android Studio's Run button.

**Tests:** about 100 JVM unit tests across the `domain/` rules, plus Compose UI tests and a Room migration test in `androidTest/`.

---

## Status

| Milestone | | |
|---|---|---|
| M0–M7 · Core app | ✅ | Theme, brand, evening ritual, Today, dump + notes, rhythms, widget, calendar, Notion |
| Side menu + keyboard fix | ✅ | One-tap navigation everywhere |
| LM1 · Daily log data + domain | ✅ | Migration, sleep score, tip, guesser, anchor merge |
| LM2 · Close the day + sealed | ✅ | L1, L3, day ring, mood orbs, sky, motion M1–M5 |
| LM3 · Good morning, sleep | ✅ | L2, sleep dial, score, week chart, motion M6–M8 |
| LM4 · Anchors + auto sources | 🟡 | L4, Codeforces, Health Connect, screen time: built, not yet checked on the phone |
| LM5 · Polish + bug pass | ⏳ | The full bug-pass table in `DAILY_LOG_SPEC.md` §9 |

---

## Privacy

Everything stays on the device. There are only two network calls, both optional and read-only: the **Notion** pull (the token lives only in the app's DataStore) and the **Codeforces public API** for your accepted problems. There are no analytics and no crash SDKs.

## Where things live

- [`docs/ORBIT_SPEC.md`](docs/ORBIT_SPEC.md): the product and design spec, and the source of truth.
- [`docs/DAILY_LOG_SPEC.md`](docs/DAILY_LOG_SPEC.md): the Daily log addendum (L1–L4, sleep score, auto anchors).
- [`docs/notes/`](docs/notes): design notes · [`docs/TASKS.md`](docs/TASKS.md): milestone checklist.
- [`brand/`](brand): the mark, launcher icon layers and animated splash.
- [Figma file](https://www.figma.com/design/qnVdIo12tFyUCWLpYyPrJ4): every screen, the components and the foundations.

<p align="center"><br><sub><i>A little more life, a little less chaos.</i></sub></p>
