# Orbit 3.0 — Blocks, phone wellbeing and one evening (Claude Code brief, part 5)

This extends `docs/ORBIT_SPEC.md`, `docs/DAILY_LOG_SPEC.md`, `docs/CALENDAR_SPEC.md` and `docs/QUICK_CAPTURE_SPEC.md`. Their philosophy (ORBIT_SPEC §1) and design system (§4) still apply, and **§1 overrides this document**, except for the changes listed in section 12. Where this document doesn't cover something, choose the calmest, simplest option and note it in the milestone report.

Written against `main` at `0cdca46` (database version 4, versionName 2.0).

---

## 0. How to work

1. **Do milestone V0 first.** It cleans the public repo. Nothing else is committed before it.
2. Save this file unchanged as `docs/ORBIT_3_SPEC.md`, then apply the edits in section 12.
3. Write a half-page design note **before** coding each of these, in `docs/notes/`:
   - (n) usage collection: cursor, overlap, gaps and session building;
   - (o) check-in timing without a foreground service;
   - (p) drag, snap and calendar writes on the Shape screen;
   - (q) encrypted backup format and restore.
4. Show me a plan of 12 lines or fewer, then wait for my "go". After that, work through the milestones without stopping, except for:
   - the stops marked **STOP** in this document;
   - a build error you can't resolve after three attempts;
   - a decision that would contradict ORBIT_SPEC §1.
5. **Figma has the screens that are new in kind** (section 1.1). Compare against those. Build everything else from the existing components in the same language, and show me screenshots from Orbit dev at the end of each milestone.
6. All device checks go to **Orbit dev**. The real app holds real data. Update it only when I ask.

---

## 1. What this is

Orbit 2 helps me plan. Orbit 3 connects the plan to the day, and the day to what I learn from it.

| Part | In one line |
|---|---|
| **A · Task size** | Every task is Quick, Medium or Deep, and looks it. |
| **B · Shape your day** | Every task is a block of time. I drag it onto the day, move it up and down, and slot it where it fits. |
| **C · Top 3 widget** | Today's three stay on the home screen all day. |
| **D · One evening** | One flow instead of two: today, tomorrow, place. Or a one-tap short night. |
| **E · Phone** | Private phone wellbeing: every usage event, kept forever, only on this phone. |
| **F · Commitments (3.1)** | A pause before saying yes to something new. |
| **G · Decisions (3.1)** | What I chose, why, and how it turned out a month later. |

**Scope:** 3.0 is Parts A–E. Parts F and G ship as **3.1**, straight after. Don't build them, or their tables, in 3.0.

### 1.1 Figma frames
File `qnVdIo12tFyUCWLpYyPrJ4`, page **"Orbit — Blocks & phone"** (`62:469`). All text is sample data.

| # | Frame | Node ID |
|---|---|---|
| S1 | Shape your day (tray, selected block) | `63:475` |
| S2 | Dragging a block | `63:579` |
| S3 | Shift the rest | `63:670` |
| S4 | Everyday blocks | `64:629` |
| P1 | Phone (full scroll) | `64:742` |
| E1 | Evening, step 1 of 3 | `65:690` |
| E2 | Short night | `65:777` |
| — | Components: size marks, Day block, Tray block | `62:470` |

---

## 2. Rules for this version

### 2.1 Data promises. Treat any violation as a bug
1. **My data is never deleted.** No delete button, no "clear" action, no automatic expiry and no destructive migration for usage data, tasks, logs, commitments or decisions.
2. **Usage data never leaves the phone.** No network code may touch it. It never appears in calendar events, Notion, logs, crash output, or anything else that syncs.
3. **No cloud copy.** Android's cloud backup is turned off for the whole app (section 3).
4. **There is a local backup**, encrypted, on the phone (section 3).
5. **The repo is public.** Only invented data goes into it: code, tests, previews, seeds, docs, screenshots and commit messages. No real names, emails, courses, clubs, projects, notifications, or app usage.
6. **Honest gaps.** When Orbit has no data for a period, it says so. It never shows zero for "unknown".

### 2.2 Tone
- Say **"drift"**, never "wasted". No red, no scores, no "limit exceeded".
- Patterns are observations: "on nights like this, you slept less". Never causes, never diagnoses. Orbit doesn't claim to detect burnout.
- Every question has an easy out.

---

## 3. V0 · Repo cleanup and backup

### 3.1 Clean the public repo
- **Already done (21 Dec):** `screenshots/` was removed from `main`, from the `v2.0` tag and from git history. Confirm this with `git log --all -- screenshots`, and don't repeat it. If a local clone or branch still has the old history, never push it.
- `CLAUDE.md` is gitignored but still tracked. Remove it with `git rm --cached CLAUDE.md`. The local copy stays.
- Look at every remaining image and frame of video in `docs/` (including `docs/Orbit-walkthrough.mp4`). List anything personal and replace it with dummy screenshots from Orbit dev.
- Replace personal demo names in seeds, previews, tests, README and docs, everywhere in the repo:

| Kind | Use instead |
|---|---|
| Person | Asha |
| Tasks | "Read chapter 4", "Fix login page", "Reply to Sam", "Draft project report" |
| Courses | CS101, MA101 |
| Events | "Robotics club sync", "Dentist" |

  The copyright line in `LICENSE` stays.
- Add `scripts/check-public.sh`, and run it before each commit. It fails if any tracked file is also gitignored, or if a tracked file matches an email address outside an allowlist (`you@gmail.com`, `example.com`) or a term in `.private-terms`. That file is gitignored; create it empty and tell me to fill it in.
- **STOP** only if you find more personal data in the history. Show me what and where. Don't rewrite history or force-push without my explicit yes.

### 3.2 Turn off cloud backup
Today the manifest has `allowBackup="true"` with empty rules, so Android's defaults apply, and those include databases and settings.
- Set `android:allowBackup="false"`.
- In `data_extraction_rules.xml`, exclude every domain under `<cloud-backup>`. In `backup_rules.xml`, exclude every domain too.
- Verify on the device with `adb shell bmgr backupnow com.gurnoor.orbit.dev` and record the output.
- **Ship 3.2 and 3.3 together.** Otherwise the real app briefly has no backup at all.

### 3.3 Local encrypted backup
Android deletes an app's private files when the app is uninstalled, so the copy has to live outside them. Shared storage can be read by some other apps, so the copy has to be encrypted.
- **Contents:** `orbit.db`, `wellbeing.db`, and settings **without** the Notion token.
- **Where:** a folder I pick once through the system folder picker (suggest `Documents/Orbit`). Accept only on-device storage (`com.android.externalstorage.documents`). Refuse cloud providers with one calm line.
- **Encryption:** AES-256-GCM, in 1 MB chunks with a unique nonce each, chunk order authenticated, and a versioned header. The key comes from a passphrase I set: PBKDF2-HMAC-SHA256, a random salt and at least 600,000 iterations. A copy of the derived key is kept, wrapped by Android Keystore, so weekly backups don't ask me.
- **Opening it on a laptop, unencrypted:** `tools/open_backup.py`. Copy the backup over by USB, run the script, type the passphrase, and it writes a plain folder: both SQLite databases plus one CSV per table. The copy on the phone stays encrypted, because other apps can read shared storage.
  - It works offline and uses one dependency (`cryptography`).
  - It refuses to write inside a git repository or a OneDrive, Dropbox or Google Drive folder.
  - Test it against a dummy backup made by the app, so both sides agree on the format.
- Say plainly at setup: "If you forget this passphrase, nobody can open the backup, including Orbit."
- **When:** weekly through WorkManager while charging, and **Back up now** in Settings.
- **Consistency:** checkpoint the WAL and copy inside an exclusive transaction. Decrypt and run `PRAGMA integrity_check` on the new file before it counts.
- **Rotation:** keep the newest 4 verified files. Each is a complete copy, so removing an older one loses no data. Never remove a file until a newer one is verified.
- **Restore:** in Settings and in onboarding. If the app already holds data, first save an encrypted safety copy, then ask once.
- Settings shows "Last backup · Sunday" and the caption "Lives only on this phone. Copy it to your laptop now and then, in case the phone is lost."

---

## 4. Part A · Task size

### 4.1 Sizes

| Size | Default | Mark | Where it goes |
|---|---|---|---|
| **Quick** | 5 min | small moon, 8dp | the Quick ones tray, outside Big 3 |
| **Medium** | 30 min | planet, 14dp | Big 3 or the to-do list |
| **Deep** | 90 min | large planet with a ring, 20dp | Big 3 |

The marks are drawn in text/secondary, and in text/powder once done. Size is also written out for TalkBack ("Deep, 90 minutes").

### 4.2 `TaskSizer` (pure Kotlin)
- An explicit duration in the text wins, using `DumpParser`'s duration rules: ≤ 15 min → Quick, 16–59 → Medium, ≥ 60 → Deep. The exact minutes are kept.
- **Quick words:** reply, message, text, call, check, send, pay, order, book, remind, ask, confirm, email.
- **Deep words:** read paper, study, revise, write, build, implement, design, deep work, focus, report, practice, prepare.
- Otherwise Medium. If both kinds match, the first word in the text wins.
- The guess shows as a preselected chip. One tap changes it, and my choice is never guessed over again.

### 4.3 Behaviour
- Size chips appear wherever a task is created or edited: Today's quick add, the task edit sheet, Plan, and dump triage. Quick capture stays untouched: no questions at capture.
- **Quick task put in Big 3:** show a `GentleNote`: "This one's small. Keep it with your quick ones?" with **Move it** and **Keep it here**. It never blocks, and never asks twice for the same task.
- **Existing tasks** have no size. Show the guess as a faded mark until I confirm it or place the task.

### 4.4 XP follows size, not slot
Today a Big 3 task gives +30 and any other +10, which rewards putting small tasks in Big 3.
- New: Quick +10, Medium +20, Deep +40. The slot no longer matters.
- Awards already earned never change.

---

## 5. Part B · Shape your day

The idea: a task isn't real until it has a place in the day. Each task is a physical block whose height is its time.

### 5.1 The screen
Full screen, no nav bar. It opens from the timeline card on Plan and on Today (tap the card, or **Shape**).
- **Top:** the day's name in Title/lg, and one line: "4 h 30 m free · 3 h planned". If planned time exceeds free time: "There's more here than the day holds. Something can wait." That's information, with no warning styling.
- **Middle:** the day from 07:00 to 24:00 at **88dp per hour**, so 15 minutes is 22dp and can be grabbed. It scrolls, and opens at now (today) or at the first event (tomorrow).
- **Bottom:** the **tray**, a white sheet with unplaced blocks in a horizontal row: Big 3 first, then the Quick ones block, then other open tasks. Each chip shows the size mark, title and minutes. The tray collapses while dragging.
- The screen's one orange element is **Done** (Plan: returns to the plan).

### 5.2 Gestures

| Gesture | Result |
|---|---|
| Long-press a tray block and drag | It lifts to its real height and follows the finger, with a live time label ("14:15–15:45") |
| Drop on the day | It snaps to a quarter hour and becomes a solid Orbit block |
| Long-press a placed Orbit block and drag | Moves it up or down |
| Drag the bottom handle of a selected block | Resizes it, 15 min to 8 h |
| Drag a block back to the tray | Removes its time; the task stays |
| Tap a block | Selects it: **Done**, **Exact time** (opens the existing `BlockSheet`), **Back to tray** |
| Drag near the top or bottom edge | Auto-scrolls |

- Haptic `CLOCK_TICK` on each 15-minute step, `CONFIRM` on drop.
- **Classes and events from other calendars don't move.** They're the fixed walls the day is built around.
- Dropping onto something busy is allowed. They sit side by side (`TimelineLayout`), with a `GentleNote` offering the nearest free slot.
- TalkBack actions on each block: 15 minutes earlier, later, longer, shorter, back to tray. Every drag has this equivalent.

### 5.3 Calendar writes
- Dropping a block is a deliberate act, so **drop writes to the Orbit calendar**, on release only and never while dragging. A snackbar offers **Undo**, which restores the exact previous time.
- One event per task, updated in place through the existing ledger (`task:<id>`). Writes are serialised with the existing lock.
- If there's no calendar permission or no Orbit calendar, blocks still work and are kept only in Orbit (`scheduledStart`/`scheduledEnd` with no event id). One line says so. The timeline must therefore merge local blocks with calendar events.
- Dashed still means suggestion. `SlotSuggester` uses the task's own minutes instead of `defaultBlockMinutes`.

### 5.4 Quick ones
- All Quick tasks planned for a day share **one** block, "Quick ones", as long as their sum rounded up to 15 minutes. Opening it shows a checklist.
- The calendar event is titled only "Quick ones", with no task names.
- Its ledger reference is `quick:<date>`. When the last item is removed, the event goes too. Completed items don't shrink it.

### 5.5 Everyday blocks (S4)
Meals, getting ready and the gym take real time. Without them, "free" is a lie.
- **Set once**, from Shape or Settings: name, length, a **window** ("Lunch, 45 min, somewhere between 12:30 and 14:30") and days. Suggested: Getting ready, Breakfast, Lunch, Dinner, Gym. Nothing is on until I switch it on.
- **`EverydayPlacer`** (pure Kotlin) puts each one in its window: the earliest spot that touches no class or event. If I place a task there, the everyday block moves within its window. If nothing fits, it stays at the start of its window and sits beside the clash. It never moves my tasks.
- On Shape I can drag one for that day only, or drag it off for that day. The setup doesn't change.
- They count as busy for free time, suggestions and Shift the rest. They have no checkbox, no XP and no reminder, and nothing is ever said about one being skipped.
- **They stay in Orbit** and are never written to Google Calendar.
- If a calendar event already has the same name inside the window, use that event instead of adding a second one.
- Table: `everyday_blocks(id, name, icon, minutes, windowStart, windowEnd, daysMask, enabled, order)` and `everyday_overrides(blockId, date, start?, skipped)`.

**Breathing room:** suggestions leave at least 10 minutes between blocks, rounded up to the next quarter hour. It's given up before a task is. It never limits what I drag.

### 5.6 Learning how long things take (`DurationLearner`, pure Kotlin)
**No Start button and no extra step.** Orbit learns from the tick I already make, mostly on the widget.
- When a placed task is ticked, estimated time = tick time minus its start. The start is the block's start, or the end of whatever came before it that day if that is later. Other events in between are subtracted.
- **Use it only when it's believable:** between a quarter and three times the planned length, and ticked before Look back. Anything ticked later than that teaches nothing.
- Usage data may sharpen it: long drift stretches inside the block are subtracted. The corrected value is kept in `wellbeing.db`, not on the task.
- "Bigger than it looked" also counts as a sign that this kind runs long.
- Group by kind, from `TaskSizer`'s words: reading, coding, writing, practice, messages, other. After **5** believable samples, use the median, rounded to 15 minutes.
- **It shows up only as a better first guess:** the length chip is already set to "2 h", with the caption "Reading usually takes you about 2 h". I can change it as before. It's never framed as being slow.
- Table: `task_durations(taskId, kind, plannedMin, estimatedMin, at)`.

### 5.7 Shift the rest (`DayShifter`, pure Kotlin)
For when the day has slipped. On Today, when an unfinished Orbit block's end has passed, the timeline card shows a quiet link: **Shift the rest →**. No notification.
- Take today's open Orbit blocks that haven't finished, keep their order and lengths, and place each in the first free gap from now (rounded up to 15 min), ending by 22:00.
- A block I'm in the middle of stays put.
- Anything that doesn't fit goes to the tray: "These can wait. Nothing is lost."
- Show the result as dashed blocks first. **Move them** applies it all, with one Undo. **Leave it** closes it.

---

## 6. Part C · Top 3 widget

Extend the existing 4×2 `OrbitWidget`. Don't add a second one.
- **Shows:** today's three as rows (checkbox, size mark, title on one line), a small ring, and "Next · Read chapter 4 · 14:00".
- **Tapping a checkbox completes the task** through a Glance action, using the same `TaskRepository` path so XP and the daily surprise behave the same. Tap again to undo.
- Tapping a row opens Today.
- **After 18:00 with no plan for tomorrow:** the bottom line reads "Evening plan, whenever you're ready", as now.
- **After "Set tomorrow":** still today's three until the 04:00 boundary, then tomorrow's.
- **Nothing planned:** "Nothing planned, and that's okay." and **Pick one thing**.
- At larger sizes (4×3 and up), also show the next two blocks.
- Never show phone usage on the widget.

---

## 7. Part D · One evening

Today the evening is two separate rituals: Plan tomorrow, and Close the day. Adding a review would make three. This version makes it **one flow of three short screens**, reached from the 20:00 nudge, the Plan tab, or Log → Evening.

| Step | On screen | Replaces |
|---|---|---|
| **1 · Today** (E1) | Look back, mood, one phone line | Close the day |
| **2 · Tomorrow** | Energy, anything on my mind, choose up to three | Plan tomorrow |
| **3 · Place** | Shape your day for tomorrow | "Your day" on Plan |

- Target: about 3 minutes in total. Every step can be skipped, and leaving halfway loses nothing.
- Finishing step 3 (or skipping it) goes to the existing wind-down screen, which no longer asks how today felt.
- **The day seals itself** when I leave step 1, with the same +10 XP once a day. Daily anchors stay on the Log tab, since most fill themselves in; step 1 shows only those still open, as one row.
- Opening Log → Evening after planning shows step 1 alone.

**Short night (E2).** A link at the bottom of steps 1 and 2: "Tired? Short night: pick one thing and stop." One screen, three suggestions, one tap. Orbit places it in the first free slot inside the app (no calendar write until I touch it), and the evening is over. It counts as a planned day like any other. After 23:00 the flow opens here first, with "Do the full evening" as the link.

### 7.1 Look back
- Each of today's planned tasks is one row, already filled in when it was ticked: **Done** or **Not today**.
- "Not today" offers one optional tap: *Day got full · Bigger than it looked · Something came up · Didn't feel like it*.
- Quick ones are one row, never one each. Skipped automatically when nothing was planned.
- **Carried three times:** the row asks "This one keeps moving. What would help?" **Make it smaller** (edit title and size; the note keeps the original) · **Give it a time** · **Let it go** (off the list, kept in history) · **Ask me later** (asks again after three more).
- **"Let it go" must stop deleting the row.** Today it calls `delete`. Change it to status `LET_GO`, keep the XP rule as is, and exclude that status from every open or candidate query.

### 7.2 Is Orbit helping?
Once, after 28 days of 3.0, and then every 4 weeks in the Week view:
- Compare how often tasks **with a time** got done on their day against tasks **without one**, with the counts. Show it only with at least 10 of each: "Placed tasks got done 14 of 20 times. Unplaced ones, 9 of 21."
- Also compare with the weeks before 3.0, where the old data allows it.
- If there's no difference, say so: "Placing tasks hasn't changed much yet." It's a check on Orbit, not on me.

---

## 8. Part E · Phone

### 8.1 Storage
A **separate** Room database, `wellbeing.db`, in `context.noBackupFilesDir`, which Android's backup skips by design. Confirm that Room opens it through an absolute path, in note (n).

- `usage_apps(id, packageName UNIQUE, label, kind` [HELPS | NEUTRAL | DRIFT]`, checkIn: Boolean, firstSeen, lastSeen)`. Keep the label after an app is uninstalled.
- `usage_classes(id, name UNIQUE)`
- `usage_events(id, ts: epoch ms, type: Int, appId, classId?, UNIQUE(ts, type, appId, classId))`. **Raw, as Android reports it, every event type, kept forever.** Use 0, not null, for "no class" so the unique key works.
- `usage_sessions(appId, start, end, …)` and `usage_days(date, …)`: derived. They can always be rebuilt from `usage_events`, so a better algorithm later can use the full history.
- `usage_coverage(from, to)`: the periods Orbit actually has events for.
- `usage_offsets(ts, zoneId, offsetMinutes)`: a row whenever the time zone changes.
- `check_ins(id, appId, sessionStart, askedAt, reply` [CHATTING | SCROLLING | LOOKING_UP | NONE]`, repliedAt?)`

### 8.2 `UsageCollector`
- Android keeps detailed events for only a few days, so Orbit copies them out regularly: on app open, on each check-in tick, and every 6 hours through WorkManager.
- Read from the last stored event minus 10 minutes, and insert with IGNORE. Overlap is what makes it safe.
- **The first run takes everything Android still has**, so history starts a few days back.
- If the oldest event available is newer than the cursor, record a gap in coverage.
- Query to a day past now and drop future-stamped events. Some phones file events into a future-dated bucket after the clock has been wrong.
- Nothing from this package is written to Logcat: no package names, no counts.
- Report the real database growth per day in the milestone report.

### 8.3 `SessionBuilder` (pure Kotlin)
- An app is in front from `ACTIVITY_RESUMED` until it is paused or stopped with no other activity of that app resumed. Screen off, lock and shutdown also end it.
- Returning to the same app within 60 seconds continues the same **stretch**, so a glance at a message doesn't reset it. The time away isn't counted.
- **Measures per day (04:00 boundary):** total screen time (union, so split screen isn't counted twice), time per app, opens per app, unlocks, longest stretch, drift time, first and last use, and use after the bedtime I confirmed (or 00:00 with no entry).
- The home screen, Orbit itself and the system UI don't count as apps.
- Add `<queries>` for `MAIN`/`LAUNCHER` to the manifest, or app names can't be read on Android 11+.

### 8.4 Labels
- Everything starts **Neutral**. On first opening, Orbit lists my 8 most-used apps and suggests **Drift** for short-video and social feeds. I confirm each one.
- A label applies to the whole history, because it only changes how raw data is read.
- **Check-in replies refine it:** a stretch I called "Chatting" doesn't count as drift.

### 8.5 The 15-minute check-in
When I've been in a check-in app for 15 minutes in one stretch, one notification:

> **15 minutes on Instagram**
> Chatting, or drifting?
> **Chatting** · **Scrolling** · **Looking something up**

- **On for Instagram at first.** Any other app can be switched on in Settings → Phone. The 15 minutes is adjustable (10–60).
- The reply is saved. "Scrolling" replaces the notification with one line, then it disappears by itself after 10 seconds: "Noted. Next up: Read chapter 4 at 16:00." With no next block: "Noted. That's all."
- **Once per stretch, never repeated or escalated.** At least 45 minutes between check-ins and at most 4 a day. Ignoring it is fine, and is stored as NONE.
- If I've left the app by the time it's due, don't post.
- **In quiet hours (22:00–07:30):** at most one a night, silent, with no vibration.
- **Its own channel**, "Phone check-ins", outside the two-per-evening cap for plan nudges. Lock-screen visibility is private, so the app's name doesn't show there.
- `CheckInPolicy` is pure Kotlin: given now, the current stretch, earlier check-ins and settings, it returns post, wait-until, or nothing.

**Timing without a foreground service** (note (o)):
- Use one `AlarmManager` alarm of type `ELAPSED_REALTIME` (**not** a wakeup type). It never wakes a sleeping phone; it runs when the phone is next in use.
- Each tick reads recent events. If a check-in app is in front, set the next alarm for exactly when the stretch reaches 15 minutes. Otherwise tick again in 10 minutes. Because the tick is shorter than the limit, no stretch is missed.
- This needs exact alarms and an "Unrestricted" battery setting on Samsung. Explain both on one calm screen. Without them, check-ins may come late, and Orbit says so.
- Re-arm on boot, time change, app update and app open.
- **If the V1 spike shows this is unreliable, STOP.** The alternative is a foreground service with a permanent quiet notification, and that's my decision.

### 8.6 Screens
**P1 · Phone** (from the side menu, and from the phone line in the evening flow)
- **Hero (powder):** today's screen time in Title/lg, with "About 40 m less than your usual Tuesday" only when there are at least 3 earlier Tuesdays. No goal and no limit.
- **The day strip:** one horizontal band from 04:00 to 04:00 showing when the phone was in use. Helps is text/powder, Neutral is umber at 30%, Drift is umber at 70%. Blocks from Shape are outlined above it, so plan and reality sit on top of each other.
- **Apps:** a list with icon, name, time, opens and label. Tapping one shows its last 4 weeks, times of day and longest stretches.
- **App icons:** the app's own icon, read from the phone at runtime with `PackageManager` and never bundled in the repo. Use the icon's monochrome layer where it has one (Android 13+), tinted text/secondary on a 40dp card-raised tile. Otherwise convert the icon to a single umber tone. If an app is uninstalled, show the stand-in grid icon. The icons drawn in P1 are stand-ins.
- **Small facts:** unlocks, longest stretch, first and last use, use after bedtime.
- Day, Week and Month chips. Days without data are soft outlines.

**P2 · Phone line in Evening step 1 (E1)**
- "3 h 10 m on your phone today" and "50 m of it was drift". Tapping opens P1. It's information; there's nothing to fill in.

**P3 · Patterns** (inside P1, `PatternFinder`, pure Kotlin)
- Compares days on: drift after 23:00 vs sleep length and score; total drift vs mood; unlocks during Deep blocks vs whether they got done; first use after waking vs that day's done count.
- Show a pattern only with at least 14 usable days, at least 5 in each group, and a clear difference (sleep ≥ 20 min, or ≥ 15 percentage points).
- Always show the counts: "On 6 nights with Instagram after 23:00, you slept about 45 m less than on the 11 without." Then: "A pattern, not proof."
- Otherwise: "Still getting to know your days · 9 of 14".

**P4 · Block quiet** (shown on a finished Deep block)
- "90 m block · 71 m away from the phone · 4 pickups". Shown on tap only, never as a score and never pushed.
- Time in a Helps app counts as working time.

### 8.7 Permission
Reuse the existing usage-access explainer, with this added: "Orbit keeps this on your phone only. It's never uploaded, and you can turn it off any time." If access is off, P1 shows one line and a link. No nagging.

---

## 9. Part F · Commitments (3.1, not in this build)

Built in 3.1. See docs/ORBIT_3_1_SPEC.md, which replaces this section where they differ.

For projects, clubs, hackathons, courses and favours: things that take hours every week, not single tasks.

- **Entry:** the side menu, "→ Commitment" in dump triage, and a chip when a dump contains words like *hackathon, join, apply, register, volunteer, lead, organise*.
- **The gate, one screen, about a minute:**
  1. What is it?
  2. Hours a week (stepper) and until when (date or "open").
  3. **"You're already carrying"**: active commitments with their hours, and a line such as "About 14 h a week. Your calendar has around 22 h free this week."
  4. "What would give way?" Pick from the list, or "Nothing, there's room".
  5. "If it started tomorrow, would you still say yes?" **Yes** · **Let me sleep on it** · **Not this time**.
- **It never blocks a yes.** When the hours don't fit, it says so once, plainly: "That's more than the week has. Still your call."
- **Sleep on it** brings it back in the next evening's Look back. No notification.
- **Yes** creates the commitment and offers to save it as a decision, already filled in.
- **The list:** active, paused, finished and declined. Finished ones keep their history. Every 4 weeks the Week view asks, on screen only: "Still worth its 5 h?" with Keep, Pause or Finish.
- Free hours come from the next 7 days' calendar between 09:00 and 22:00. With no calendar access, leave that part out.

---

## 10. Part G · Decisions (3.1, not in this build)

Built in 3.1. See docs/ORBIT_3_1_SPEC.md, which replaces this section where they differ.

- **Fields:** the decision; options considered (optional); what I chose; why; what I expect to happen; confidence (50–95% in steps of 5); review date (default 30 days).
- Only the first, the choice and the confidence are required. It can be started from a dump item.
- **When it's due** it appears in Look back, one per evening at most, with no notification: my original words, then "How did it go?" **As expected** · **Partly** · **Differently**, and one optional line, "What did you learn?".
- The original entry is locked after 24 hours. Later thoughts are added below it, so I can't rewrite what I believed.
- **After 10 reviewed decisions**, show calibration: "When you felt about 80% sure, it went as expected 6 times out of 10." Partly counts as half. Below 10: "7 more and Orbit can show how your confidence compares."
- Outcomes can be good after a poor decision, and the reverse. Say so once, on the empty state: "This is about how you decide, not about being right."

---

## 11. Data, tests and milestones

### 11.1 Migration 4 → 5 (`orbit.db`, additive)
- `tasks` += `size` (nullable), `sizeConfirmed` (default 0), `estimateMin` (nullable), `carryCount` (default 0), `bigThreeNoteDismissed` (default 0), `letGoAt` (nullable).
- `TaskStatus` += `LET_GO`. `EventSource` += `TASK`, `QUICK`.
- New `task_reviews(taskId, date, outcome, reason?)`, `everyday_blocks`, `everyday_overrides`, `task_durations`.
- `rollover` also adds 1 to `carryCount`.
- `Migrations.ALL` gets `M4_5`. A migration test must show that every v4 row survives.

### 11.2 Unit tests (JVM, invented data only)
- **`TaskSizer`:** at least 25 phrases, explicit durations, and both-kinds cases.
- **`DayShifter`:** keeps order and length, respects fixed events, never ends after 22:00, overflow goes to the tray, a running block stays.
- **`SessionBuilder`:** app switches, a 59 s and a 61 s gap, screen off, split screen, a missing pause event, reboot, crossing 04:00, a time-zone change.
- **`UsageCollector`:** overlapping reads add no duplicates; a gap is recorded; future events are dropped.
- **`CheckInPolicy`:** 14:59 and 15:00, once per stretch, the 45-minute space, the cap of 4, quiet hours, left the app.
- **`PatternFinder`:** nothing at 13 days, group minimums, small differences stay hidden.
- **`EverydayPlacer`:** a free window, a class inside it, a full window, a day override, a same-name calendar event.
- **`DurationLearner`:** believable limits, late ticks ignored, events subtracted, 4 vs 5 samples, the median.
- **Backup:** round trip, wrong passphrase, one flipped byte, a truncated file, chunks swapped.
- **`PrivacyGuardTest`:** scans the source tree. Files with network code (`Notion.kt`, `ContestRepository.kt`, `AutoAnchorSync.kt`, and any new file using a connection) must not refer to the wellbeing package, and that package must not use network or `Log`.

### 11.3 Manual bug pass

| # | Scenario | Expected |
|---|---|---|
| 1 | 3 days next to Samsung's Digital Wellbeing | Per-app times within 5%, or the difference explained |
| 2 | 15 min in the check-in app | One notification within about a minute of the mark |
| 3 | 14 min, leave for 30 s, return | It still arrives at 15 min of use |
| 4 | Phone in a pocket overnight | No wakeups caused by Orbit; no visible battery cost |
| 5 | Reboot, then use the phone without opening Orbit | Logging and check-ins continue |
| 6 | Usage access revoked | One calm line; history stays |
| 7 | Orbit not opened for 3 days | No lost events, or an honest gap |
| 8 | Drag a block across a class | They sit side by side, with a note; nothing else moves |
| 9 | Drag quickly 10 times | One calendar event, at the last position |
| 10 | Undo after move, resize and remove | The exact previous time returns |
| 11 | Block moved in Google Calendar | Orbit follows |
| 12 | Airplane mode | Everything here works |
| 13 | Uninstall Orbit dev, reinstall, restore | All data back |
| 14 | Font scale 1.3 and TalkBack on Shape | Usable without dragging |
| 15 | Visual audit | One powder hero, at most one orange, no red |

### 11.4 Milestones (commit after each)

- **V0 · Clean and safe:** section 3. **Done when** the check script passes, cloud backup is verified off, and a backup restores on Orbit dev.
- **V1 · Start logging:** 8.1–8.3, plus the check-in timing spike on the phone. **STOP** and report: delay across 10 tries, and behaviour after 3 hours idle. Then ask whether to update the real app, because every day without logging is history that can't be recovered.
- **V2 · Size:** migration 4 → 5 and Part A.
- **V3 · Shape your day:** Part B, compared with S1–S4. **STOP** after dragging works on the phone, so I can feel it before the rest is built on top.
- **V4 · Widget and one evening:** Parts C and D, compared with E1 and E2.
- **V5 · Phone:** 8.4–8.7, compared with P1.
- **V6 · Bug pass:** 11.3, README, and version 3.0 (versionCode 3).
- **Then 3.1:** Parts F and G, with their own plan and "go".

---

## 12. Edits to existing rules

- **ORBIT_SPEC §1 and §10:** "at most two notifications per evening" now covers plan nudges only. Phone check-ins follow 8.5.
- **ORBIT_SPEC §10:** exact alarms are allowed for the check-in only. Still no foreground services.
- **ORBIT_SPEC §7.2:** XP by size (4.4).
- **ORBIT_SPEC §5 Plan and Wind-down, DAILY_LOG_SPEC §6.2:** replaced by the one evening flow (Part D).
- **CALENDAR_SPEC §1:** "every write comes from a tap" becomes "from a tap or a drop".
- **CALENDAR_SPEC §5.5:** suggested length comes from the task.
- **Drawer:** add Phone after Kept notes (Commitments and Decisions in 3.1).
- **CLAUDE.md** (local only): "Orbit 3 addendum: docs/ORBIT_3_SPEC.md. Usage data never leaves the phone and is never deleted. Public repo: invented data only."

---

## 13. Decided
1. **Late-night check-ins:** one silent check-in a night during quiet hours.
2. **Dropping a block** writes to the Orbit calendar straight away, with Undo.
3. **Logging is built early**, so history starts as soon as possible.
4. **3.0 is Parts A–E.** Commitments and Decisions are 3.1.
5. **Laptop copies are plain**, phone backups are encrypted.
6. **App icons use style A, Umber:** each app's real icon, tinted one quiet colour (8.6). Not powder, and not coloured by label.
