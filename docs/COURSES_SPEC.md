# Orbit: Online courses addendum (3.3.2)

"I'm doing a Coursera course and want it planned." Name it, say how many hours are left, tap the days and a time. Orbit works out the sessions, puts them in the Orbit calendar and says when you'd finish. `ORBIT_SPEC.md` §1 wins everywhere. Works for any course; nothing is read from or sent to Coursera.

## O1 · Courses (side menu → Courses)
- **Hero** (the one powder block): this week's sessions and the next one.
- **A card per course:** days and time, and "Until around Thu 18 Feb". When every session is behind you it says so, calmly.
- **Calm lines, only when true:** calendar off, no Orbit calendar, some sessions not on the calendar yet ("Update").
- **Primary (the one orange element):** "Add a course".

## O2 · A course
- **Name** (required) and an optional **link**. A pasted Coursera link fills in an empty name from its address; the link goes in the event, so a session opens the course.
- **Hours left:** 5, 10, 20, 40 or − / +.
- **When:** seven day toggles, a start time, 30 m to 2 h a session.
- **First day** (until it has begun), **Also on days off** (off), colour, reminder (10 min before by default; the calendar's own).
- **The line above the button** says what will happen: "12 sessions of 1 h, every Tue and Thu from 5 Jan. You'd finish around 11 Feb."
- **Clash:** a GentleNote with how many sessions meet something in your calendars and, when there is one, the nearest start that's free every time. Never blocks.

## Rules
1. Writes come only from a tap, only to the Orbit calendar. Changing days off is such a tap.
2. **One weekly event per study day** (`study:<slot id>`), ending with that day's last session.
3. **Sessions needed = hours left ÷ session length, rounded up.** They're laid out from now on, skipping days off. A new day off moves the finish later instead of dropping a session.
4. **Past sessions stay as they were.** Re-planning ends the old events at the last session that happened and starts new ones. The one exception: a day off that includes today covers all of today, so a session from this morning moves later as well.
5. **Hours left counts sessions that went by as done.** Orbit never asks and never says "missed"; change the number if it's different.
6. Name, link, colour and reminder change in place.
7. A weekly session whose time was moved in Google keeps that time when days off change. Deleted in Google = not recreated unless I tap Update or save.
8. Removing a course takes the sessions ahead and keeps the past. Every change has Undo.

## Data (9 → 10)
New tables `study_plans`, `study_slots`. Setting none.

## Not in this version
Reading progress from Coursera (it has no public API for learners), different times per day, and deadlines (they'd be a countdown).
