# (f) How auto anchors and manual taps merge

**Rule: auto can only add.** For each anchor and day: `effective = override ? manual : max(manual, auto)`. The anchor is **done** when `effective ≥ target`.

**Storage.** `habit_checks` gets a new primary key, `(habitId, date, source)`, so manual and auto never overwrite each other:
- `MANUAL` row: `value` (taps or stepper dots), `at`, and `overrideAuto` (set by "Undo for today").
- `AUTO` row: `value` (the computed count), `at`.

The writer only raises the auto value (`max(old, new)`). A later failed fetch, such as Codeforces in airplane mode, never lowers it.

**Migration 1 → 2** is hand-written, because the primary key changes. Each old `(habitId, date)` becomes `(habitId, date, 'MANUAL', value = 1, at = date 12:00, overrideAuto = 0)`. New `Habit` columns get defaults: `kind = MANUAL`, `target = 1`, `moment = ANY`, `icon = "spark"`, `activeInLog = 1`. Old `DayPlan.feeling` rows are mapped into `mood_entries`: Heavy → DRAINED, Okay → OKAY, Good → HAPPY, with `reflection` as the note.

**Actions** (all in `AnchorStatus`, pure Kotlin, so the repository only persists the result):
- **Tap a manual tile:** manual goes 0 ↔ target.
- **Stepper on a counted anchor:** manual = n.
- **Long-press an auto-done tile → "Undo for today":** manual = 0 and `overrideAuto = true`. When auto fires again the same day, `effective` stays at the manual value, so the tile stays undone (bug row 8). Tapping it afterwards sets manual = target and the tile is done again.
- **The next day** starts clean, because the override lives on that day's row only.

**XP**, keyed `habit:<id>:<date>` (the existing idempotent key):
- When `effective` first reaches the target that day: +15, through `award()`. A duplicate key does nothing.
- "Undo for today" deletes that key. This is the **only** anchor removal, a user-initiated correction like un-completing a task.
- **Decision:** un-toggling a *manual* tile removes the check but keeps the +15 (§1: XP never goes down for a mis-tap). Re-tapping won't double-award because the key already exists.

**Counting for Rhythms (Week view) and "N this month".** Count distinct `(habitId, date)` pairs where the effective value is at least the target. Raw rows aren't counted:
- a manual row and an auto row on the same day count once;
- Codeforces at 2 of 3 counts zero.

`HabitRepository` exposes `doneDays(from, to)`, built from rows and habits through `AnchorStatus`. The week dots, the header's "19 CHECK-INS" and the tiles all read from it. This is unit-tested.

**Mood, sealing and XP.**
- One +10 per day covers both "reflection" and "seal". It uses the existing `reflection:<date>` key, so saving a mood in 09 and sealing in L1 gives +10 once (§9 sealing row).
- Sealing sets `sealedAt` and is idempotent.
- Unsealing (before 04:00) clears `sealedAt` but keeps the XP, as with the manual un-toggle.

**Auto sources run in `AutoAnchorSync`.** It runs when Log opens, hourly through WorkManager, and on relevant writes (plan set, dump triaged). It computes today's value for each `AUTO_*` anchor whose permission or input is available, then upserts the AUTO row and awards XP as above. Without the permission, or with no Codeforces handle, there's no AUTO row and the anchor simply works as a manual tile. There's never an error state.
