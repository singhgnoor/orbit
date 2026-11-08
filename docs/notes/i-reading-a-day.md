# (i) Reading a day: Instances, all-day events, the 04:00 boundary, free gaps

**The window.** A DayClock day `d` is `[startOf(d), endOf(d))`, which by default is `[d 04:00, d+1 04:00)` in local wall time. It's converted to instants through `ZonedDateTime` in the device zone, so 23- and 25-hour days come out right.

**Query.**
- Use `Instances.CONTENT_URI/<beginMs>/<endMs>`, so recurring events expand.
- Projection: `EVENT_ID, BEGIN, END, TITLE, ALL_DAY, CALENDAR_ID, DISPLAY_COLOR, EVENT_COLOR_KEY, STATUS, SELF_ATTENDEE_STATUS`.
- Keep rows where `CALENDAR_ID ∈ visibleCalendarIds ∪ {orbitCalendarId}`, `STATUS != CANCELED` and `SELF_ATTENDEE_STATUS != DECLINED`.
- The Orbit calendar always counts, so Orbit's own blocks never vanish from Plan.

**All-day events.** They're stored as UTC-midnight bounds, so an instant window in IST (+5:30) also overlaps yesterday's all-day event. Example: d = 10 Nov starts at 9 Nov 22:30Z, so a 9 Nov all-day event [9 Nov 00Z, 10 Nov 00Z) overlaps it. The fix: read all-day rows as UTC **dates** and keep a row only if its `[beginDate, endDate)` contains `d`. They go to `AllDayStrip`, never block time and never count in free math. The "N events" count covers timed events only.

**Timed events → `TimelineItem`.**
- Each item has `eventId`, `title`, `start/end: ZonedDateTime`, `colour`, `style`, `past` and `calendarId`.
- Colour: the `cal/*` token for our seven keys, else `DISPLAY_COLOR` (see note g).
- Style: Orbit when the id is in `OrbitEvent` with source BIG3, otherwise Busy.
- `past = end ≤ now` (Today only): drawn at 55% alpha, with no wording.

**Positions vs durations.**
- The timeline axis is **wall-clock**. y = (minutes of local time since `startHour`, +1440 after midnight) × hourHeight / 60, clipped to `[startHour, endHour]`.
- Durations and free minutes are **real elapsed time** (`Duration.between` on `ZonedDateTime`).
- On a DST day the labels stay honest and the free math stays correct.
- Items are at least 22dp tall. Overlapping items take side-by-side lanes (greedy, max 2); a third or later concurrent item folds into a "+n" chip on lane 2.

**FreeGapFinder (pure).**
- Inputs: busy intervals, window, `minGap = 30`.
- Sort by start, merge when `next.start ≤ cur.end` (touching merges), then emit the gaps ≥ minGap inside the window.
- Plan window: 08:00–23:00.
- Today: gap captions use 07:00–23:00. "free before it" = `now` → the next event start.
- Suggestions (dashed) are **not** busy for the summary. They are subtracted only for caption placement, so a caption never sits under a dashed block.
- Captions show only for gaps ≥ 45 min.
- `freeSummary`:
  - no events → "A wide-open day.";
  - one event → "Just one thing on — <title> at HH:MM.";
  - otherwise → the free minutes between the first start and the last end, rounded to the half hour: "About 4 h free between classes".

**Reactivity.**
- `DayReader.day(d): Flow<DayView?>` emits `null` without READ_CALENDAR, and the section hides.
- Refresh triggers:
  - a `ContentObserver` on `CalendarContract.CONTENT_URI` with descendants (Instances changes notify there), debounced 500 ms;
  - a resume tick;
  - `ACTION_TIMEZONE_CHANGED`.
- The now line comes from a separate minute ticker aligned to the minute boundary, so it never triggers a provider re-query.
- Each refresh also runs ledger reconcile (note g): moved or deleted Orbit events update or drop their rows quietly.

**Existing code.**
- `CalendarRepository` stays as the low-level reader. It gains the new projection, the all-day date rule and event ids.
- `DayReader` sits on top of it, so `AutoAnchorSync` (the focus-block anchor) keeps working through the same `events()` call.
- The old `calendarIds: Set<String>` key (empty = all) is migrated once into `visibleCalendarIds: Set<Long>`:
  - non-empty → the same ids;
  - empty → every synced calendar except holidays, birthdays and "Contacts' important dates".
- The anchor reads the new key.
