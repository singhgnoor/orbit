# m · Any-length blocks and the to-do checklist (v3, first pass)

What changed after four days of real use, and why.

## Any start, any length for Big 3 blocks
- Before: tapping "Suggested 17:00" or "+ Add" wrote a block straight away at the default length (1 h).
  The only other way in was a hidden long-press with a start-only picker.
- Now every route opens one **block sheet** (`ui/calendar/BlockSheet.kt`): the "+ Add" on a dashed
  suggestion, the slot's "Suggested 17:00" line, the slot's real time line ("12:30 · 90m"), and
  long-press → "Give it a time".
- The sheet shows start, end and length. Length chips are 30m/45m/1h/90m/2h/3h, and −15m/+15m reach
  any length from 15 min to 8 h (`domain/BlockLength.kt`, unit-tested). Tapping the end time sets the
  length; an end before the start runs past midnight.
- A clash shows as the usual GentleNote with "Use 19:00". It never blocks the button.
- Nothing is written until "Add to calendar · 12:30–14:00" is tapped. On a slot that already has a
  block, the button says "Save" and moves or resizes it in place. `CalendarService.add` upserts by
  `task:<id>`, so this doesn't create a duplicate. "Remove from calendar" deletes the block.

## To-dos are their own checklist
- #todo dump items no longer mix into the Plan candidates. They get a **To-dos** section right under
  the slots. The circle means *done*. Tapping the row puts it in a Big 3 slot ("+ Big 3", then "In slot 3").
- Done = `TaskRepository.completeDumpItem`: it becomes a done task for today (+10 XP) and leaves every
  list. Undo deletes that task and its XP and puts the thought back.
- The same checklist shows on **Today**. A ticked to-do moves up into today's list struck through.
  Unticking it there leaves it as an open task for today; it doesn't go back to To-dos. **Dump** shows a "✓ Done" button on #todo items, with Undo.
- "+ Add a to-do…" on Plan adds a #todo thought, the same as typing it in Dump.

## Tidying the candidate list
- Holding any candidate offers **Already done** and **Let it go**, both with Undo. Already done marks
  it done today (with XP). Let it go removes it.
- Let it go is hidden for Notion tasks: a Notion sync would re-create them.

## No schema change
Everything uses existing columns (Triage.TASK, tasks.status). The real app's database stays at version
4, so updating it carries no migration risk.
