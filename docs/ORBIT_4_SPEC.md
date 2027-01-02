# Orbit 4.0: Plan your week (part 7)

"I want to go to the gym four times this week. I don't mind which days." Say how often, let Orbit find the times, tap once, and get on with the week. `ORBIT_SPEC.md` §1 wins everywhere.

## 1. What this is
Orbit plans tomorrow well, but nothing held a **count with flexible days**. Everyday blocks have fixed days and no tick, rhythms are daily, commitments are only hours, and the weekly intention counted planned evenings whatever its text said.

4.0 adds no new kind of thing. A rhythm can now be "N times a week", and its sessions get a place in the week.

| Part | What it does |
|---|---|
| **Weekly rhythms** | A rhythm can be 1 to 7 times a week, with a length, a part of the day and, if wanted, favourite days |
| **Your week** (W1) | Monday to Sunday: classes, study, sessions and free hours |
| **This week's things** | Tasks for "sometime this week", with no day yet |
| **Plan the week** (W2) | An optional step in Sunday's evening flow |
| **Intentions that count** | The weekly intention can follow a rhythm |

## 2. Rules
1. **The week starts on Monday at 04:00.** At 00:30 on Monday it's still Sunday.
2. **Done is the normal check-in** (`habit_checks`), with the same XP. There is no second record of it. A check-in on a day with no session counts just as much.
3. **One session of a rhythm a day.**
4. **Nothing is missed.** A session whose day has passed without a check-in gets no label, mark or count. While the week has room, Orbit may offer another time, one offer per session, there until it's answered or the week ends: **Move it** · **Let it go**. On Monday everything starts fresh and nothing is carried over.
5. **Today's session is still on all day**, also after its time: maybe it just isn't ticked yet.
6. **Counts are positive:** "2 done · 2 planned". Never "2 left", never "2/4" on the new screens.
7. **A full week is fine.** When fewer sessions fit: "3 fit this week." Nothing more.
8. **Dashed = suggestion.** Suggestions are worked out fresh and never saved.
9. **Orbit writes to the calendar only when I tap,** and only to the Orbit calendar. Without calendar access everything works and stays in Orbit.
10. **No new notification.** Sunday uses the usual 20:00 nudge, inside the same two-per-evening cap.
11. **Rest days are left free.** Midsems and holidays don't stop rhythms: they only clear classes and study sessions.

## 3. Weekly rhythms
- In the rhythm sheet: **Every day** or **Times a week** (1–7), then length (15 min to 4 h), part of the day and favourite days (optional).
- Part of the day: Morning 06:00–12:00, Afternoon 12:00–17:00, Evening 17:00–22:00, Any time 09:00–22:00.
- **One week can differ.** "Only twice this week" changes that week, not the rhythm. 0 = not this week. Changing the rhythm later never changes a week that was set.
- **On the daily log** it shows on days with a session. On other days it sits under "Also this week", and it never counts as an open anchor.
- **Gym counted twice:** when an everyday block has the same name, Orbit offers to turn it into the weekly rhythm (the block is switched off, not deleted). Until then the block isn't counted as busy for weeks where the rhythm is on.
- **A rest day on a day with a session:** the session stays. Only suggestions keep off rest days.
- **Put away, or back to every day:** the sessions from today on go, with their events, and one Undo brings them back. What's been stays.
- **A lower number than what's placed:** placed sessions stay. Only 0 takes that week's remaining ones away.

## 4. How times are found (`WeekPlanner`, pure Kotlin)
**In:** the rhythms, each day's busy time (events, classes, study, task blocks, everyday blocks, tasks with a time), rest days, sessions already placed, and check-ins.

**How many:** this week's number, minus check-ins, minus sessions today or later, minus the ones let go.

**Which days**, in this order:
1. the most favourite days;
2. the most even spread over the week, counting check-ins and sessions already placed, and Sunday as next to Monday;
3. the days with the most free time;
4. the earliest.

**What time:** the first quarter hour that fits in the part of the day, with 10 minutes of breathing room on both sides. Breathing room is given up before a session is. Today counts from now.

**Several rhythms:** the one with the fewest days to spare goes first. Sessions never overlap each other.

**Same as last week:** last week's days and times, moved on seven days. When a time is taken, the nearest free one that day; when the day is full or a rest day, a new day is found as above. Sessions that were let go aren't copied.

## 5. Your week (W1)
Full screen, from Today and from the side menu (**Your week**, after Today). Not a new tab. Log's "Week" view stays what it is: it looks back, this looks ahead.
- **Hero** (the one powder block): this week's rhythms, each with "2 done · 2 planned".
- **Seven rows**, Monday to Sunday: the day, bars for what's on it, sessions, and "about 5 h free". Free time uses `CommitmentLoad.freeMinutes`, so it's the same number as on Commitments. With no calendar access, leave it out.
- **This week · Next week.** It opens on the week to plan: on Sunday the coming one. Tapping one of today's sessions always opens this week.
- **Hold and drag** a session to another day. It keeps its time if that's free there, else it takes the nearest free one. Every day it may go to is also a TalkBack action.
- **Tap** it for the day, an exact time and the length, or **One fewer this week**: that place isn't suggested again. A time that meets something else gets a GentleNote with the nearest free one, and may be kept. A session whose day went by only has **Let it go**.
- **Tap a rhythm** in the hero for this week's number (Not this week, or 1 to 7).
- What's dashed and on screen stays put: a change in the calendar never moves it. **Same as last week** and **Suggest again** replace it.
- **This week's things:** the list and a field to add one.
- **Primary (the one orange element): Set the week.** It saves the dashed sessions exactly as shown and writes them. One Undo. The button is only there while something is dashed.

## 6. This week's things
- `tasks.weekOf` = the Monday of the week. Set from Your week, Dump ("This week") or the task sheet. On Sunday those mean the coming week, and say "Next week".
- **Any week is fine** takes it out of the week again. A thing that got a day stays in the list with its day.
- They come first among the candidates when planning a day of that week.
- When the week is over they're ordinary candidates again. Nothing is said, and it isn't a carry.

## 7. Plan the week (W2)
- On Sunday the evening flow has one more step after Tomorrow: **Your week**, for the coming week. Skippable like the others, left out on a short night, and only there when I have a weekly rhythm. The bars count four then.
- **Not this week** goes on without saving anything. With nothing dashed the button is **Next: place tomorrow**.
- **Same as last week** is one tap. In the first week, rhythms are suggested from scratch.
- It can be opened on any day for the current week; on Sunday it's for the next one.

## 8. Intentions
- The intention sheet gets **Counts:** "Evenings I plan" (as now) or one of my rhythms. A rhythm counts its check-in days that week.
- Editing an intention must keep what it follows. (`RhythmsViewModel.saveIntention` builds a new row, so it must pass `habitId` on.)

## 9. Calendar
- **One event per session** (`rhythm:<session id>`), never a repeating one, because the days differ. New `EventSource.RHYTHM`, kind BLOCK, colour PERSONAL.
- Moving a session updates its event in place. Removing it, or letting it go, removes the event.
- Moved in Google: `reconcile` copies the new day and time to the session, also into another week: then it's that week's session. Deleted in Google: the session goes too, and isn't recreated.
- An event only counts as deleted when its calendar is still there and could be read, and Orbit isn't removing it itself (`SessionFollow`). Otherwise the session stays.
- A day is read as the calendar's events plus the sessions from `rhythm_sessions`; their calendar copies are left out. So a session shows once, also without calendar access.
- No reminder on these events (§2.10).
- **Free time:** sessions count as busy, once. Like task blocks they belong in `OWN_BLOCKS`, and their time is added from `rhythm_sessions`, so it's right with and without a calendar.
- Days off and "clear Orbit's blocks" leave sessions alone.

## 10. Data (10 → 11, additive)
- `habits` + `timesPerWeek`, `sessionMin`, `windowStart`, `windowEnd` (minutes of the day), `preferredDays` (bit 0 = Monday). All nullable; `timesPerWeek` null = a daily rhythm, as before. `target` stays what one day needs.
- `tasks` + `weekOf`, nullable.
- `intentions` + `habitId`, nullable; null = planned evenings, as before.
- New `rhythm_sessions(id, habitId, date, start, minutes, letGo)`.
- New `week_plans(weekStart, setAt, skippedAt)`.
- New `week_rhythms(weekStart, habitId, times)`: what that week was set to.

The encrypted backup copies the whole database, so it needs no change.

## 11. Milestones
- [x] **1** · This spec, `WeekPlanner` with tests, database 11
- [x] **2** · Weekly rhythms: the sheet, Log, Today and day planning
- [x] **3** · Your week, dragging, calendar writes. Still to check on the phone: that class events and cleared dates reach real Google Calendar.
- [x] **4** · Sunday's step, this week's things, intentions
- [x] **5** · Bug pass, README, version 4.0
- [x] **On an emulator, in Orbit dev (2027-01-02):** the update from 3.3.2, all 85 device tests, and a walk through every new screen and Sunday's evening
- [ ] **On the phone, in Orbit dev:** one session set, moved and removed in real Google Calendar, and how dragging feels

## 12. Not in 4.0
- **4.1:** a short look back at the week; placing commitment hours the same way.
- **4.2:** saved week types (exam week, holiday week); a light month view.
- **Maybe:** gym from Health Connect workouts.
