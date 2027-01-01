# Orbit: Classes addendum

Extends `docs/CALENDAR_SPEC.md` and replaces its C6 ("Set up my week", §6.7). `ORBIT_SPEC.md` §1 still wins everywhere.

## 1. What it's for
"I have this subject three times a week." One page, one pass: name it, tap **M W F**, set the time, **Add to calendar**. It repeats every week until the term ends, in the Orbit calendar.

What was wrong with C6: it was hidden three levels deep in Settings, a subject that meets three times took four sheets, times moved in 15-minute steps, and a changed class never reached the calendar.

## 2. Where it lives
- **Side menu → Classes**. Settings → Calendar → Timetable opens the same screen.

## 3. K1 · Classes
- **Term:** two cards, Starts and Ends. Before anything is saved the guess is next Monday to the end of the fourth month. Changing a date updates every class that's already on the calendar, with Undo.
- **Hero** (the one powder block): the week as a grid. Mon–Fri, plus Sat/Sun when used; the hours stretch to fit the earliest and latest class; overlapping classes sit side by side.
- **Subjects:** one card each: colour bar, name, and one line per time ("Mon · Wed · Fri  10:00–11:00 · L3"). Tap to edit.
- **Reminder** before class: None (default), 5, 10 or 15 min. It's the calendar's own reminder, never an Orbit notification.
- **Primary (the one orange element):** "Add a class".
- **Calm lines, only when true:** calendar access is off; no Orbit calendar picked; some classes aren't on the calendar yet ("Update"); the term has finished ("Start the next term").
- **Remove all** keeps its one confirmation.

## 4. K2 · A class
- **Subject** (required, free text: "CS301 Algorithms" or just "Algorithms").
- **One or more times.** Each has seven day toggles, Starts, Ends, length chips (50 min, 1 h, 1 h 30, 2 h, 3 h) and an optional room. **+ Another time** covers a lab, a different time on one day, or twice in a day.
- **Time picker:** every hour and every five minutes as a grid, so any time is two taps.
- **Colour:** seven swatches. Until one is picked it follows Settings → Event colours → Classes.
- **A live sentence** above the button says what will happen: "Every Mon, Wed and Fri, 4 Jan to 30 Apr."
- **Clash with another class:** a GentleNote. Never blocks.
- **Primary:** "Add to calendar" (new), "Save changes" (existing), "Save class" when there's no calendar to write to.

## 5. Rules
1. **Writes come only from a tap**, only to the Orbit calendar.
2. **One weekly event per class day** (`slot:<id>`), so moving just Wednesday in Google stays easy.
3. **The past stays as it was.** Once a class has met, changing its day or time ends the old series and starts a new one from the next class. Name, room, colour and reminder change in place.
4. **Nothing is written into the past.** A class added mid-term starts from today.
5. **Dropping a class mid-term** asks one question: from today on, or the whole term. Before it has met, it just goes.
6. **Only what changed is written.** Each event remembers what Orbit last wrote (`orbit_events.signature`), so saving one class never disturbs another one you moved in Google.
7. **Deleted in Google = not recreated** unless I tap Update or save that subject.
8. **Every change has Undo**, and it restores exactly what was there. Remove all asks first instead.
9. **Removals go two at a time** (`removeGradually`, note g). Rows on their way out lose their `sourceRef`, so adding the class again can't pick up an event that's about to go. They leave Orbit's timeline at once.
10. Dates here are real calendar dates, not the 04:00 day: a term starts on a Monday, even at 01:00.
11. `UNTIL` is the end of the last local day, in UTC.
12. The room is the event's location.

## 6. Data (7 → 8, additive)
`course_slots` += `room`, `fromDate`, `untilDate`; `courses` += `colorKey`; `orbit_events` += `signature`. All nullable. Terms without a single subject are removed: the old screen saved its guess just by being opened. Setting: `classReminderMinutes`.

## 7. Not in this version
Every-other-week classes, attendance (it would judge), and clashes with events outside the timetable (Your day already shows those side by side).

## 8. Days off (3.3.1)
"Midsems are 1 to 6 March." "Tomorrow was declared a holiday." Tap the days, and the calendar is free.

- **K1, section Days off:** a card per day off that's today or ahead, plus dashed **+ Midsems** and **+ Holiday**.
- **K3, the sheet:** a month. First tap = one day, a later tap stretches it, the next starts over. Holiday has Today and Tomorrow. Optional name. "Show its name in the calendar" adds one all-day line, marked as free time (on for midsems, off for a holiday). When Orbit had planned blocks there, one switch clears those too (off by default); their tasks stay on the day without a time. The line above the button says what will happen.

Rules:
1. A day off **leaves dates out** of the weekly events (`EXDATE`). Nothing is deleted, so it uploads as an edit and everything returns when the day off goes.
2. It counts for every class in the term, also ones added or edited later.
3. **Only classes and study sessions** (3.3.2: sessions move later, `COURSES_SPEC.md` §3). Exams, contests, things from a dump and events from other calendars are never touched.
4. **The past stays as it was:** only today and ahead can be picked. Today counts as a whole, so a class from this morning makes way too. A day off that has begun keeps its first day; removing it brings back classes from today.
5. A weekly class whose time was moved in Google keeps that time; only its weeks off change. A single class moved by hand in Google stays where it was put.
6. If every week of a class is off, its event goes, and comes back with the day off's removal.
7. Undo restores the days, the line and the cleared blocks.

Data (8 → 9): new table `days_off`.
