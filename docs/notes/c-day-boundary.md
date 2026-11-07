# (c) The 04:00 day boundary

**Rule.** "Today" is the local date of `now − dayStart`. The default `dayStart` is 4 h and it can be changed in Settings. So 01:30 on Monday still belongs to Sunday, and anything done then counts toward Sunday.

**One source of truth.** `DayClock(dayStartMinutes)` is a pure Kotlin class:
- `today(now: LocalDateTime): LocalDate` returns `(now − offset).toLocalDate()`;
- `tomorrow(now)` returns `today(now) + 1`, the date an evening plan targets;
- `startOf(date): LocalDateTime` returns `date.atStartOfDay() + offset`, used for "this logical day" ranges.

No other code calls `LocalDate.now()`. Everything goes through `AppClock`, which returns `LocalDateTime.now()` plus a debug-only day offset ("Simulate next day" adds 24 h). Debug builds can therefore exercise rollover without touching the system clock.

**What depends on it.**
- **Plan target.** Evening planning at 23:50 or 00:40 both target the same "tomorrow".
- **Fresh start.** Today shows screen 06 when no `DayPlan(date = today, setAt != null)` exists.
- **Rollover.** On app start/resume, in the nudge receiver and in the widget worker, `rollover(today)` runs one idempotent SQL update: every OPEN task with `plannedFor < today` gets `plannedFor = null, slot = null, carriedFrom = <old date>`. These become Plan candidates with the meta "from earlier". DONE tasks keep their date, so history stays intact. Nothing is labelled overdue and nothing is counted.
- **Once-per-day rules.** "Plan set +50 XP" is keyed `plan:<planDate>`, drop events `drop:<date>`, habit check-ins `habit:<id>:<date>`. Each award is inserted only if its key doesn't exist, so repeating an action never double-awards.
- **Week strip and intentions** use ISO weeks (Monday start) of the logical date.
- **Nudges** use the same clock: the evening slot belongs to plan date `today + 1`.

**Changing the boundary.** Changing the setting re-keys "today" immediately, and the next rollover pass applies it. Moving it earlier can make a plan that was "today" become "yesterday's". That is acceptable: tasks move on quietly as candidates and nothing is lost.

**Tests.** 03:59 belongs to the previous day and 04:00 to the new one; offsets 0 and 6 h; a DST jump (local dates, no instants, so a 23- or 25-hour day doesn't break it); tomorrow at 00:30.
