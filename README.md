<p align="center">
  <img src="docs/readme/banner.png" alt="Orbit — A little more life, a little less chaos." width="100%">
</p>

<p align="center">
  <i>You have enough on your mind. Let this app take care of the rest.</i><br>
  <b>Your reminders. Your thoughts. Your plans. Your progress.</b><br>
  One space. Your pace. Your life.
</p>

<p align="center">
  <a href="#why-its-built-this-way">Why</a> ·
  <a href="#new-in-40">New in 4.0</a> ·
  <a href="#a-day-with-orbit">A day with Orbit</a> ·
  <a href="#features">Features</a> ·
  <a href="#xp-and-levels">XP</a> ·
  <a href="#design-system">Design</a> ·
  <a href="#architecture">Architecture</a> ·
  <a href="#build-and-run">Build</a> ·
  <a href="#status">Status</a> ·
  <a href="#license">License</a>
</p>

---

Orbit is a personal Android app: one calm place for reminders, thoughts, plans and progress. It replaces Notion, Google Calendar and paper notes, works hand in hand with Google Calendar since 2.0, since 3.0 helps you shape the day and see where your phone time goes, since 3.1 gives you a calm minute before a new yes, and since 4.0 plans the week with you. It's built for one phone and isn't for release.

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

---

## Why it's built this way

Most planners run on streaks, red "overdue" labels and reminders that get louder. They work by making you feel behind. I wanted to know what a productivity app looks like when it's designed **against burnout instead of for engagement**. Every decision below comes from that one rule.

| Decision | Why |
|---|---|
| **The rule is a spec, not a vibe** | "Never make the user feel unproductive" is written as hard product rules in [`ORBIT_SPEC.md` §1](docs/ORBIT_SPEC.md). Red, a countdown, a broken streak or an "overdue" label count as **bugs**, not style choices. |
| **Progress only goes up** | Lifetime XP, planned days and check-ins can never drop. Treats spend a separate *spendable* balance, so a bad week can't undo a good month. |
| **Missed tasks move on quietly** | There's no overdue state. Unfinished tasks become candidates for tomorrow, so the list never turns into a pile of guilt. |
| **Three things, sized by energy** | Light, Steady or Full gives 1, 2 + 1 optional, or 3 slots. You plan what you can actually do, not what you wish you could. |
| **The day ends at 04:00** | `DayClock` treats *now − 4 h* as today. A late night still counts as the day you were living, and midnight doesn't cut it in half. |
| **Two nudges, then silence** | `NudgePolicy` allows at most two notifications an evening, nothing from 22:00 to 07:30, and every nudge has a "Not tonight" that cancels the follow-up. |
| **Nothing happens without a tap** | Calendar suggestions stay dashed until you add them. Orbit writes only to its own calendar, and a clash is a note, never a warning. |
| **The rules live in pure Kotlin** | `DayClock`, `PlanSizing`, `NudgePolicy`, `XpRules`, `DumpParser`, `DayShape`, `PatternFinder` and the rest have no Android dependencies and more than 400 unit tests. The rules that protect you are exactly the ones that must never regress. |
| **Small and boring on purpose** | A manual `AppContainer` instead of Hilt, `AlarmManager.setWindow` instead of the exact-alarm permission, and everything on the device. It means fewer moving parts and no permissions the app doesn't need. |
| **One calm visual language** | Warm paper only. One powder hero per screen, at most one orange element, and never red. The colour budget is enforced through `OrbitTheme`, so screens can't drift. |

---

## New in 4.0

**Plan your week.**

| | |
|---|---|
| 🏋️ **A few times a week** | "Gym, four times a week", on any days. Say how long it takes and when you like it, and Orbit finds times that fit around your classes and calendar. |
| 🗓️ **Your week** | Monday to Sunday on one screen: what's on, what's free, and a place for each rhythm. Hold a session to move it to another day. Dashed ones are only ideas until you set the week; then each gets its own calendar event. |
| 🌱 **Nothing is missed** | A day went by? Orbit may offer another time that week, or you let it go. Counts only say what's done and planned. Rest days stay free. |
| 📌 **This week's things** | Tasks for "sometime this week", with no day. They come up first when you plan one. |
| 🌙 **Sunday evening** | One extra step for the coming week, with "Same as last week". Easy to skip, and no new notification. |

## New in 3.3.2

**An online course, planned around everything else.**

| | |
|---|---|
| 💻 **Plan a course** | Name it or paste its Coursera link, say how many hours are left, tap the days and a time. The sessions land in your Google Calendar, and Orbit says when you'd finish. Side menu → Courses. |
| 🔎 **Finds a free time** | If some sessions meet something in your calendar, it offers the nearest start that's free every time. |
| 🌊 **It flows** | A holiday moves sessions later instead of dropping them. Change the hours or days any time; what already happened stays. |

## New in 3.3.1

**Midsems and holidays.**

| | |
|---|---|
| 📝 **Midsems** | Tap the first and last day. Classes make way, and "Midsems" shows across those days as free time. Side menu → Classes → Days off. |
| 🌴 **A holiday, just declared** | Today, tomorrow or any day: one tap and the day is clear. Blocks you planned in Orbit can go too. |
| ↩️ **Nothing is lost** | Take the day off away, or tap Undo, and the classes are back. |

## New in 3.3

**Your classes, in your Google Calendar, in one pass.**

| | |
|---|---|
| 🎓 **Add a class** | Name the subject, tap **M W F**, set the time, **Add to calendar**. It repeats every week until the term ends. Side menu → Classes. |
| 🧪 **Labs and odd days** | *+ Another time* gives one subject a second time, with its own days and room. |
| 🗓️ **Your week at a glance** | Every class in one small grid, each subject in the colour you pick. |
| ✏️ **Change it mid-term** | Weeks that already happened stay as they were; only what you changed is written. Every change has Undo. |
| 🔔 **A reminder, if you want one** | 5, 10 or 15 minutes before, from your calendar app. Off by default. |

---

## New in 3.2

**The same calm app, now quick and smooth, on older phones too.**

| | |
|---|---|
| ⚡ **Opens fast** | About 0.35 s from cold instead of 1.8 s, and a thought can be typed 0.3 s after the tap. |
| 🧈 **Scrolls smoothly** | About 2% of frames arrive late while scrolling Today, down from 19%. Lists build only the rows you can see. |
| 👆 **Pages follow your finger** | Opening something slides it in. On Android 14+ the back gesture drags the page with your thumb. |
| 📱 **Phone screen** | Changing an app's label takes a moment, not over a minute, however long your history is. Nothing is ever deleted. |
| 🔋 **Quieter in the background** | The widget refreshes on a timer only when you have placed one, and large downloads are rarer. |
| 📦 **Smaller** | A 7 MB download instead of 40 MB. |
| 🎨 **Block colours** | Tap a block on Shape your day and pick one of seven calm colours. It stays with the task when you move it. *(3.2.1)* |

Measured on a Galaxy M33 with invented data (300 notes, 107 thoughts, six months of phone history), against the unoptimised development build of 3.1. Nothing about how Orbit treats you has changed.

---

## New in 3.1

**A minute before a new yes, and an honest look back at your choices.**

<p align="center"><img src="docs/readme/commitments.png" alt="Before you say yes, when the week is full, Commitments and the Week card" width="100%"></p>

| | |
|---|---|
| 🪨 **Commitments** | The clubs, courses and roles that take hours every week, next to the free time your calendar really has. |
| 🚪 **Before you say yes** | A one-minute pause for something new: what it takes, what you already carry, what would give way. *Yes*, *Let me sleep on it*, or *Not this time*. |
| 🔗 **Part of** | Link a task to a commitment, and its time on Shape adds up. Every four weeks the Week view asks if it's still worth its hours. |
| 🔀 **Decisions** | What you chose, why, and how sure you were. The words lock after 24 hours, so looking back is honest. |
| 🪞 **How it went** | When the day comes, the evening shows your own words and asks. After ten, Orbit shows how sure you felt next to how it went. |

<p align="center"><img src="docs/readme/decisions.png" alt="The decision form, the evening review, one decision, and how your choices turned out" width="100%"></p>

Orbit **never blocks a yes**. It says plainly when something doesn't fit, and the choice stays yours. There are no notifications, no scores and no counts of what you turned down.

---

## New in 3.0

**One evening, three small steps, and a calm look at your phone.**

| | |
|---|---|
| 🌙 **One evening flow** | *How did today go?* → *What's for tomorrow?* → *Place them*. The ticks you made today fill in step 1, and each step can be skipped. |
| 🧩 **Shape your day** | Hold and drag tomorrow's tasks onto a timeline around your classes. Move, resize, send back to the tray; Undo is always one tap. |
| 🍽️ **Everyday blocks** | Getting ready, meals, the gym: tell Orbit once, and "free" really means free. |
| 📏 **Task sizes** | Quick, medium or deep. Orbit guesses from the words and learns how long things really take. XP follows size (+10 / +20 / +40). |
| 😴 **Short night** | Tired after 23:00? Pick one thing for tomorrow and stop. Orbit places it in the first free slot. |
| 📱 **Phone** | Where your phone time went, by day, week or month, next to your plan. Gentle check-ins after a stretch in an app you pick, and patterns once there's enough history. |
| 🔐 **Local backup** | An encrypted backup to a folder you choose, with a passphrase only you know. Cloud backup is off. |

Usage data **never leaves the phone and is never deleted**. There's no score, no "too much", and no red: the Phone screen just shows what happened, next to what you planned.

---

## New in 2.0

**Orbit now knows your day, and catches thoughts from anywhere.**

| | |
|---|---|
| 📅 **Your day, on a timeline** | Today and Plan tomorrow show your calendar, with the free gaps labelled. |
| ✍️ **Dump → calendar** | Write "CS101 quiz tomorrow at 10" and Orbit offers to put it on your Google Calendar. |
| ⏱️ **Times for your three** | Each planned task can get a suggested free slot, added with one tap. |
| ⚡ **Quick capture** | A home-screen widget and a lock-screen Quick Settings tile. Tap, talk, done. |
| 🏁 **Contests + timetable** | Upcoming Codeforces rounds as suggestions, and your semester's classes in one go. |

The same rules carry over: Orbit **never writes to your calendar without a tap**, **dashed means suggestion**, and **a clash is a note, never a warning**.

---

## A day with Orbit

<p align="center"><img src="docs/readme/day.png" alt="A day with Orbit: morning, today, brain dump, what's for tomorrow, shape your day, quiet" width="100%"></p>

One small ritual holds the day together: **the evening**, in three steps of about a minute each. Everything else is there when you need it. Skip it on any night, and nothing is lost.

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
- **Tick a box** to finish a task: XP follows its size, +10 quick, +20 medium, +40 deep.
- **Tap a row** to edit it or move it to tomorrow. *"Running behind? Move anything to tomorrow — nothing is lost."*
- **Your day** sits below your three: a timeline of today's calendar (see below).
- **A little something:** your first finished task opens a daily surprise. It can be XP, a treat 25% cheaper this week, a note from past you, or just the moment.
- **Fresh start:** if you didn't plan, you get *"Nothing planned — and that's okay."* Then either pick one thing, or take the day as it comes.

<br clear="right">

### 📅 Your day, on a timeline
<img align="right" src="docs/readme/yourday.png" width="46%" alt="Your day on Today and in Plan tomorrow">

**Today tab** and **Plan tab** · *new in 2.0*

- A calm timeline of your calendars: busy blocks, a soft **now** line on Today, and free gaps labelled ("1 h free", "5 h free — nothing asked of it").
- A one-line summary up top: *"Next: MA101 at 10:00"* on Today, *"About 2 h 30 m free between classes"* in Plan.
- Blocks Orbit made for your three are powder; **dashed blocks are suggestions** with a **+ Add** pill.
- **Calendar →** opens Google Calendar at that day. Past events just fade. Nothing is ever "missed" or "late".

<br clear="right">

### 🧠 Brain dump, then kept notes
<img align="right" src="docs/readme/dump.png" width="46%" alt="Brain dump and kept notes">

**Dump tab** · any time

- **Type, or hold the mic and talk.** Tag it `#todo`, `#idea` or `#worry` if you like. There's no need to sort.
- **Sort later:** send each thought **→ Tomorrow**, **→ Task** or **→ Note**. Anything left over shows up in your evening plan.
- When a thought sounds like one, a quiet chip offers **→ Commitment** or **→ Decision**. *(new in 3.1)*
- **Kept notes** have search, filters (Ideas / Projects / Journal) and pins, plus an editor that saves as you type.

<br clear="right">

### ✍️ Dump → calendar

**Dump tab** · when a thought has a time · *new in 2.0*

- **The dump saves first, always.** If Orbit spots a day or time, one small sheet asks: *"Add to your calendar?"*
- **Add** writes it to your **Orbit calendar**, with the colour picked from your words (quiz = Banana, deep work = Sage, contest = Grape, class = Blueberry). The snackbar's **Undo** really deletes it.
- **Edit** lets you set the kind, day, start, length and colour. If it overlaps something, you get a gentle note with a free time: *"16:00–17:30 is free. Keeping both is fine too."*
- **Deadlines** ("submit the report by Friday") become a **task with a due date** instead of a calendar block.
- **Not now** means Orbit never asks about that thought again. The parser runs fully on the device.

<br clear="right">

### ⚡ Quick capture: widget, tile and shortcuts

**Without opening the app** · *new in 2.0*

- **Dump widget (2×1):** tap anywhere and Orbit is already listening. Tap **Aa** to type instead.
- **Just pause.** About 1.5 s of quiet saves the thought; there's no Save button in voice mode.
- **A thought is never lost.** Swipe the sheet away mid-sentence and the words are still saved. If speech fails, you drop into typing with your words kept.
- **Has a time in it?** A dashed chip offers **+ Add to calendar** right there in the sheet.
- When it closes, you're back on your home screen, not inside Orbit. Long-press the app icon for **Dump a thought** and **Voice dump** shortcuts.

<br clear="right">

### 🔒 Dump from the lock screen

**Quick Settings → Dump** · the phone stays locked

- **Swipe down, tap the Orbit "Dump" tile, talk.** No PIN.
- **Locked means write-only:** the sheet can add a thought and show *that* thought. Nothing else in Orbit can be read from the lock screen.
- If the thought has a time, Orbit asks about your calendar **the next time you open the Dump tab**.
- **Set it up once:** Settings → Quick capture → *Add Dump to Quick Settings* (or the one-time explainer on the Dump tab, which also asks for the mic).

<br clear="right">

### 🌙 The evening, step 1: how did today go?
<img align="right" src="docs/readme/close.png" width="58%" alt="Short night, how did today go, reasons and mood">

**Plan tab** or the 20:00 nudge · about 30 seconds · *new in 3.0*

- **Already filled in** from what you ticked today: *"Two done. One moves on."*
- **Not today** on anything left, with an optional *what got in the way?* (Day got full · Bigger than it looked · Something came up · Didn't feel like it). "Bigger than it looked" teaches Orbit that task's real length.
- A task that keeps moving gets a gentle offer: **make it smaller**, **give it a time**, or **let it go**. Letting go keeps it in history.
- At most one thing you slept on, and one decision to look back at. Both can wait. *(new in 3.1)*
- **Mood** is one tap on an orb. The day seals itself when you go on.
- **After 23:00** the Plan tab opens on **Short night** instead: one thing for tomorrow, placed for you, and stop.

### 🌙 Close the day, and watch it become a star

**Log → Evening** · any time

- **Anchors fill themselves in.** Codeforces counts your accepted problems through its public API, and "Plan tomorrow" ticks itself once you plan. Tap the rest, or don't.
- **Mood:** one tap on an orb. Optional "what shaped it?" chips and a one-liner appear after you pick.
- **Seal the day** (+10 XP) drops today's star into your month sky. Everything saves on every tap anyway, and you can undo until 04:00.
- Unlogged days are soft outlines. Nothing is "missing".

<br clear="right">

### 🗓️ The evening, steps 2 and 3: plan and place
<img align="right" src="docs/readme/plan.png" width="58%" alt="What's for tomorrow, shape your day, everyday blocks and the wind-down">

**Step 2 · What's for tomorrow?** · about a minute

1. **Energy check:** Light = 1 slot, Steady = 2 + 1 optional, Full = 3.
2. **See your day:** tomorrow's timeline, e.g. *"About 2 h 30 m free between classes"*.
3. **Tap candidates** to fill the slots: leftovers from earlier days, to-dos, dump items, Notion.

**Step 3 · Shape your day** · *new in 3.0*

4. **Hold and drag** a task from the tray onto the timeline. Classes stay where they are; everyday blocks are already counted. Drag a block to move it, drag its handle to resize, or send it **back to the tray**. Every change has an **Undo**.
5. **Done** (+50 XP) lands on the wind-down: *"Tomorrow is set. You can stop now."* Orbit writes to your calendar only once you place something, and only to the Orbit calendar.

Upcoming **Codeforces rounds** (next 48 h, your divisions) show up as dashed suggestions too. They're never added unless you tap.

Not tonight? One tap, and the 21:30 follow-up is cancelled. No guilt.

<br clear="right">

### 🔔 Gentle nudges + home widget

| When | What | Only if |
|---|---|---|
| **20:00** | "Ready to set up tomorrow?" · *Plan now · Not tonight* | tomorrow isn't planned |
| **21:30** | "Still want to plan?" (once) | you didn't say Not tonight |
| **07:30** | "Today's three are ready" · *Log sleep* | you planned |

All times can be changed in Settings. Notifications reschedule after a reboot or a time change, and nothing fires during quiet hours.

The **4×2 Glance widget** shows your ring, planned days and what's next. Tap it to open Today; tap the evening line to open Plan. The new **2×1 Dump widget** sits alongside it (see Quick capture).

Calendar events Orbit adds carry **one reminder of their own** (10 min before, 30 for a timed exam), from your calendar app. Orbit's two-per-evening rule is untouched.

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

### 🗓️ Calendar settings + your timetable
<img align="right" src="docs/readme/calset.png" width="46%" alt="Settings → Calendar and Set up my week">

**Settings → Calendar** · set up once · *new in 2.0*

- **Orbit writes to:** one calendar only, called *Orbit*. Create it once in Google Calendar on the web, then pick it here. Undo removes events; edits update the same event.
- **Show on your day:** a switch for each synced calendar.
- **Event colours:** one row per kind (Focus, Exam, Contest, Class, People, Personal, Deadline). Red is never used.
- **Contests:** suggest Codeforces rounds, filtered by Div. 1 / 2 / 3 / 4 / Educational.
- **Set up my week:** semester dates, courses and slots become weekly classes until the semester ends. *Remove all* clears them in one go, two at a time, so Google doesn't restore them.

<br clear="right">

### 🧭 Getting around + Settings
<img align="right" src="docs/readme/settings.png" width="46%" alt="Side menu and settings">

- The **side menu** (top-left on every screen) jumps anywhere. A single Back always returns to Today.
- **Settings** opens from the menu or the level badge, and covers:
  - your name;
  - nudge times and the follow-up;
  - quiet hours;
  - when your day starts (04:00);
  - **Calendar** (above);
  - **Quick capture**: add the tile, mic status, speech language, on-device speech and the speech engine;
  - a Notion token for read-only plan candidates;
  - **Phone**: usage access, check-ins and which apps they watch;
  - **Backup**: the encrypted local backup and restore;
  - the treats editor.
- **Dev builds** also have a Debug panel: fire each nudge now, simulate the next day, seed the sample data, clear everything, use a fake calendar, pretend a time of day, open the capture sheet (voice, typed or as if locked) and fake speech results.

<br clear="right">

---

## XP and levels

<p align="center"><img src="docs/readme/xp.png" alt="XP awards table" width="70%"></p>

Looking back at a decision gives **+10**, once, however it went. Making a commitment or a decision gives nothing.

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
| **Calendar colours** | Google's event colours appear only as a 3dp bar or a small dot, never as a fill. Tomato (red) is never offered. |
| **Suggestions** | Dashed means "not on your calendar yet". Nothing turns solid until you tap. |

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
| **Platform** | Two Glance widgets · Quick Settings `TileService` · core-splashscreen · `SpeechRecognizer` (Google first, on-device offline) · Health Connect (read-only) · `CalendarContract` read + write |
| **Targets** | minSdk 29 (Android 10) · compile/target SDK 37 · AGP 9.5 · Kotlin 2.4 |

```
app/src/main/java/com/gurnoor/orbit
├── domain/        pure Kotlin rules, unit tested
│                  DayClock · PlanSizing · XpRules · NudgePolicy · DropPicker
│                  SleepScore · SleepGuesser · TonightTip · DialMath
│                  AnchorStatus · AutoRules · CodeforcesCounter · LogRules
│                  DumpParser · FreeGapFinder · SlotSuggester · OverlapAdvisor
│                  ColourPicker · ContestFeed · TimelineLayout · QuickCapture
│                  DayShape · BlockLength · TaskSizer · PatternFinder · HelpingCheck
│                  CommitmentLoad · ReviewQueue · Calibration · DumpChips
├── data/          Room entities + DAOs, repositories, settings, Notion,
│                  Health Connect, auto-anchor sync, seed data,
│                  CalendarRepository/Service (+ fake), DayPlanner, Timetable
├── capture/       QuickCaptureActivity, CaptureSheet, DumpWidget,
│                  DumpTileService, SpeechSource, a narrow CaptureContainer
├── wellbeing/     usage logging, sessions, check-ins (own database, no backup)
├── backup/        encrypted local backup and restore
├── notify/        channels, NudgeEngine scheduler, boot/time receivers
├── widget/        Glance home-screen widget (4×2)
└── ui/
    ├── theme/       OrbitTheme: colours, type, spacing, shapes
    ├── components/  NavBar, TaskRow, HabitTile, AnchorTile, OrbitRing,
    │                DayRing, MoodOrbs, SkyStrip, MonthSky, SleepDial…
    ├── calendar/    Timeline, YourDay, CalendarSheet, DumpOffer,
    │                CalendarSettings, SetUpWeek
    ├── evening/     the three-step evening and Short night
    ├── shape/       Shape your day and Everyday blocks
    ├── phone/       the Phone screen and its settings
    ├── commitments/ the gate, Commitments and the Week card
    ├── decisions/   the form, one decision, and how they turned out
    └── screens/     today · plan · winddown · reveal · dump · notes
                     log · rhythms · settings · onboarding · intro
```

**How a few things work:**
- **Day boundary:** "today" is the local date of *now − 4 h*, so 03:59 still belongs to yesterday.
- **Sleep score:** `45 × min(asleep / 7h30, 1) + 30 × consistency + 25 × timing`. Bedtimes are compared circularly around midnight.
- **Auto anchors only ever add:** `value = max(manual, auto)`. "Undo for today" overrides auto for the rest of the day.
- **Nudges:** `NudgePolicy` is a pure function from (now, settings, plan state) to (what to show, next alarm).
- **Calendar ledger:** every event Orbit writes is recorded in an `OrbitEvent` row, which drives undo, in-place edits and dedupe. If you delete an event in Google, Orbit drops its row quietly and never recreates it.
- **Free time:** `FreeGapFinder` merges busy blocks for the 04:00 → 04:00 day, ignores all-day events, and stays correct on DST days.
- **Capture:** `CaptureMachine` is a small pure state machine (Listening → Typing → Saved → Closed) with exactly one save per session, so a double Enter or a dismiss after saving never makes two thoughts.

The design notes for the trickier parts are in [`docs/notes/`](docs/notes): nudge scheduling, the splash handoff, the day boundary, sleep guessing, the dial maths, anchor merging, calendar writes, the dump parser, reading a day, the capture activity, speech, and the lock-screen boundary.

---

## Build and run

You need Android Studio (it supplies the JDK) and Android SDK 37.

```bash
./gradlew testDebugUnitTest                                   # domain unit tests
./gradlew assembleDev                                         # side-by-side dev build
adb install -r app/build/outputs/apk/dev/app-dev.apk          # installs com.gurnoor.orbit.dev
adb shell monkey -p com.gurnoor.orbit.dev -c android.intent.category.LAUNCHER 1
```

The **dev** build has its own package and its own data, so it installs alongside the regular build. Sample data and the Debug panel are meant for dev.

Debug builds are several times slower than what users get. To judge speed, use `./gradlew assembleDevRelease`: the real release build (R8, baseline profile) under the dev package. [`scripts/make-profile.sh`](scripts/make-profile.sh) records the profile again after larger UI changes.

The animated splash plays only when the app is launched from the launcher (or via `monkey`), not from Android Studio's Run button.

**Tests:** more than 400 JVM unit tests across the `domain/` rules (including a 39-row `DumpParser` table), plus Compose UI tests, calendar-provider tests and Room migration tests in `androidTest/`.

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
| CM1–CM5 · Calendar | ✅ | Your day, dump → calendar, Big 3 times, contests, Settings → Calendar, timetable. Bug pass in [`docs/CALENDAR_REPORT.md`](docs/CALENDAR_REPORT.md) |
| QC0–QC5 · Quick capture | ✅ | Capture sheet, Dump widget, Quick Settings tile, lock screen, shortcuts. A few hand checks are still open (widget taps on the home screen, locked tile re-run, reboot); see [`docs/notes/quick-capture-report.md`](docs/notes/quick-capture-report.md) |
| **v2.0** | ✅ | `versionCode 2` |
| V0–V6 · Orbit 3 | ✅ | Clean public repo, local backup, usage logging + check-ins, task sizes, Shape your day, one evening flow, Phone screen + patterns. Notes in [`docs/ORBIT_3_SPEC.md`](docs/ORBIT_3_SPEC.md) |
| **v3.0** | ✅ | `versionCode 3` |
| W0–W3 · Commitments and decisions | ✅ | The gate, sleep on it, task linking, decisions with a 24-hour lock, evening reviews. Notes in [`docs/ORBIT_3_1_SPEC.md`](docs/ORBIT_3_1_SPEC.md) |
| **v3.1** | ✅ | `versionCode 4` |
| Speed and smoothness | ✅ | R8, baseline and startup profiles, lazy lists, linear-time phone history, sliding pages. Not yet tried on phones with 2–3 GB of memory or on Android 10–11 |
| **v3.2** | ✅ | `versionCode 5` |
| **v3.2.1** · Block colours on Shape | ✅ | `versionCode 6` |
| **v3.3–v3.3.2** · Classes, days off, online courses | ✅ | `versionCode 7–9` |
| W1–W2 · Plan your week | 🟡 | Weekly rhythms, Your week, this week's things, Sunday's step: built and tested on an emulator, not yet checked with a real Google Calendar. Notes in [`docs/ORBIT_4_SPEC.md`](docs/ORBIT_4_SPEC.md) |
| **v4.0** | 🟡 | `versionCode 10` |

---

## Privacy

Everything stays on the device. Orbit makes only three network calls, all optional and read-only: the **Notion** pull (the token lives only in the app's DataStore), and the **Codeforces public API** for your accepted problems (`user.status`) and upcoming rounds (`contest.list`). There are no analytics and no crash SDKs.

- **Calendar:** Orbit reads and writes through Android's calendar provider, and Google's own sync uploads the events. There's no OAuth and no new network code. It writes **only** to your Orbit calendar, and **only** when you tap.
- **Phone usage:** read through Android's usage stats with your permission, stored in a separate on-device database that's excluded from every backup, and never sent anywhere.
- **Commitments and decisions:** kept in Orbit's own database. Never written to your calendar, Notion, the widget or a notification.
- **Backup:** cloud backup is off. The local backup is encrypted with your passphrase (AES-GCM, key from PBKDF2) and written only to the folder you pick.
- **Speech:** the system speech service may use the network when on-device recognition isn't available. No audio is ever stored.
- **Lock screen:** quick capture can only add a thought there. Nothing in Orbit can be read while the phone is locked.

## Where things live

- [`docs/ORBIT_SPEC.md`](docs/ORBIT_SPEC.md): the product and design spec, and the source of truth.
- [`docs/DAILY_LOG_SPEC.md`](docs/DAILY_LOG_SPEC.md): the Daily log addendum (L1–L4, sleep score, auto anchors).
- [`docs/CALENDAR_SPEC.md`](docs/CALENDAR_SPEC.md): the Calendar addendum (C1–C6) · [`docs/CALENDAR_REPORT.md`](docs/CALENDAR_REPORT.md): its milestone report.
- [`docs/ORBIT_3_SPEC.md`](docs/ORBIT_3_SPEC.md): the Orbit 3 spec (evening flow, Shape, sizes, Phone, backup) · [`docs/ORBIT_3_1_SPEC.md`](docs/ORBIT_3_1_SPEC.md): commitments and decisions.
- [`docs/QUICK_CAPTURE_SPEC.md`](docs/QUICK_CAPTURE_SPEC.md): the Quick capture addendum (Q1–Q6) · [`docs/notes/quick-capture-report.md`](docs/notes/quick-capture-report.md): its report.
- [`docs/notes/`](docs/notes): design notes · [`docs/TASKS.md`](docs/TASKS.md): milestone checklist.
- [`brand/`](brand): the mark, launcher icon layers and animated splash.
- [Figma file](https://www.figma.com/design/qnVdIo12tFyUCWLpYyPrJ4): every screen, the components and the foundations.

## License

The code is released under the [MIT License](LICENSE). Read it, learn from it, reuse it.

**The brand isn't included.** The Orbit name, the planet-and-moon mark, the launcher icon, the splash and the files in [`brand/`](brand) are not covered by the MIT License. Please don't use them for your own app or in a way that suggests it's Orbit.

The bundled fonts (Fraunces, Instrument Sans, Geist Mono) are under the SIL Open Font License 1.1; see [`THIRD_PARTY_LICENSES.md`](THIRD_PARTY_LICENSES.md).

<p align="center"><br><sub><i>A little more life, a little less chaos.</i></sub></p>
