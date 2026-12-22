# (r) Counting weekly hours; locking and reviewing decisions

ORBIT_3_1_SPEC §3–§5. What's settled before coding, and where the spec left a gap.

## Weekly hours (`CommitmentLoad`)
- **Carrying** = the sum of `hoursPerWeek` over ACTIVE commitments. Paused, finished, declined and sleeping ones don't count.
- **Free** = seven whole days starting tomorrow, 09:00–22:00 each. Starting tomorrow keeps a half-gone today out, so the number doesn't shrink as the day passes.
- Per day: calendar events, then everyday blocks placed around them by `EverydayPlacer` (that day's overrides included), merged so overlaps count once, clipped to the window. `FreeGapFinder.gaps` with its usual 30-minute minimum adds up what's left; ten minutes between classes isn't room for a club. Rounded to the hour after summing, not per day. All-day events don't block time.
- **Orbit's own task blocks don't count as busy** (ledger sources BIG3, TASK, QUICK). They are often the commitment's own hours, so subtracting them would count the same time twice. Other events do count, so a club meeting that's already in Google Calendar makes the comparison a little cautious. The copy says "about" and "around" for that reason.
- The "more than the week has" line shows when carrying + new > free. No calendar access: no free sentence and no such line. Yes always works.

## Placed time (`CommitmentHours`)
- The real length of linked tasks' blocks (`scheduledStart` → `scheduledEnd`), done or open, clipped to the period, which runs 04:00 to 04:00. Let-go tasks don't count.
- Quick tasks on a day share one block, and **each row stores the whole shared span**. Adding them up would overcount, so linked quick tasks with the same span count that span once per commitment.

## When a commitment comes back
- **Sleep on it** waits a night: it returns from the next logical day (04:00), never on the evening it was made. One row per evening, oldest first.
- **Week card:** due 28 days after `lastReviewedAt`, or `startDate`. An answer sets `lastReviewedAt`, and an answer this week (Monday start) means no second card until next week. A passed end date uses the same single slot. Making something active again restarts the 28 days.

## Locking a decision
- Editable while `now < createdAt + 24 h`, in elapsed time (instants), so a time-zone change doesn't move it.
- The rule sits in the repository and in the SQL `WHERE`, not only on the screen: a form left open past the deadline can't save over the original. No background job; `lockedAt` is stamped with the exact deadline the next time decisions are read or written, and once stamped it stays, whatever the clock does.
- Reviewing early locks the entry too. Otherwise the words could change after the outcome is known.
- "Add a thought" only inserts into `decision_notes`.

## One review per evening (`ReviewQueue`)
- Due = not reviewed and `reviewOn` ≤ today. The oldest `reviewOn` wins, then the oldest entry.
- The tables can't say "Not tonight" or "one was already answered tonight", and without that, answering one would reveal the next. Two settings hold the last evening each row type was handled. `reviewOn` and `statusChangedAt` are never rewritten to fake it.
- Not tonight keeps that decision first in line for tomorrow. Short night never asks.
- The outcome, the optional note and the +10 XP (key `decision:<id>`) are written in one transaction.

## Safety
- Migration 5 → 6 only adds: four tables and one nullable column. Its SQL is copied from the exported `6.json`; `5.json` must not change.
- `BackupManager.hasLocalData` learns the new tables, so a restore over them makes its safety copy first.
- A thought leaves the dump only when the gate or form is saved. Backing out keeps it.
- `PrivacyGuardTest` also fails if network, calendar-writing, notification or widget code mentions commitments or decisions.
