# (d) Sleep guessing from screen events

**Goal.** L2 opens already filled in with a plausible guess, so I only have to confirm it. A wrong guess is fine because it's one drag to fix. "No guess" is never an error.

**Sources, in order** (`SleepGuesser` is pure Kotlin; the Android readers just feed it data):
1. **Health Connect.** A `SleepSessionRecord` that ended in the last 18 h, if the permission is granted. The latest one wins. Source `HEALTH_CONNECT`.
2. **Screen events.** `UsageStatsManager.queryEvents(18:00 yesterday → now)`, keeping only `SCREEN_INTERACTIVE` (15) and `SCREEN_NON_INTERACTIVE` (16). This needs usage access; without it the list is empty. Source `SCREEN_GUESS`.
3. **Fallback.** The clock times of the last confirmed entry, otherwise 00:30 → 07:30. Source `MANUAL`, with the flag `isFallback`, so L2 shows "Set your times — drag either end."

**Building gaps from events.** The input is a time-sorted list of `(LocalDateTime, on/off)`.
- A gap starts at an OFF event and ends at the next ON event.
- Runs of the same type collapse: repeated OFFs keep the first, repeated ONs keep the first.
- An ON with no earlier OFF in the window is ignored, because we can't know when that gap started.
- A trailing OFF with no ON yet is ignored. The user has to be awake to open L2, so it's noise.
- **Merge.** If gap B starts less than 5 minutes after gap A ends (a phone check at 03:00), A and B merge into one gap from A.start to B.end.

**Picking the night.** Of the merged gaps, keep only those that:
- start between 21:00 and 05:00 (a circular range across midnight);
- end between 04:00 and 13:00;
- last 3–14 h.

The **longest** of them wins. Ties go to the later end.

**Which date the entry belongs to.** `SleepEntry.date = DayClock.today(wakeAt)`. A 07:20 wake gives today. A wake can't be before 04:00, so it never lands on the previous day. Bed 23:30 → wake 06:30 is 7h00, dated the wake day (bug row 2).

**Time representation (decision).** Bed and wake times are stored as `Instant`s, as the spec says: new columns in epoch milliseconds. The domain works in `LocalDateTime`, converted through the *current* `ZoneId` when read. Existing tables keep their local `LocalDateTime` columns. Changing the time zone shifts the shown clock times but never duplicates an entry, because `date` is fixed when the entry is written and is the primary key (bug row 9).

**Saving and confirming.** The guess is upserted only when there's no row for today, or the row is still unconfirmed and its source is weaker:
- `HEALTH_CONNECT` beats `SCREEN_GUESS`, which beats a fallback.
- **A confirmed entry is never overwritten.**

Dragging a handle, editing a pill, or tapping outside the dial sets `confirmedAt`. Baselines (median bedtime, typical wake) and the week chart use only confirmed rows. Unconfirmed bars draw at 40%.

**Tests.**
- merged gaps;
- a 03:00 phone check (<5 min) gets merged;
- nothing qualifies → fallback;
- a wake after 12:00 still qualifies (it's before 13:00);
- the wake date across the 04:00 boundary;
- ON without OFF and a trailing OFF are both ignored.
