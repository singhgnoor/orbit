# Orbit 3.1 — Commitments and decisions (Claude Code brief, part 6)

This extends `docs/ORBIT_3_SPEC.md` and the specs it builds on. ORBIT_SPEC §1 (never make me feel unproductive) and §4 (design system) still apply, and **§1 overrides this document**. The data promises in ORBIT_3_SPEC §2.1 apply in full. Where this document doesn't cover something, choose the calmest, simplest option and note it in the milestone report.

Written against `main` at `7d93f9a` (database version 5, versionName 3.0).

---

## 0. How to work

1. Save this file unchanged as `docs/ORBIT_3_1_SPEC.md`, then apply the edits in section 9.
2. Write a half-page design note in `docs/notes/` **before** coding: (r) how weekly hours are counted, and how decisions lock and get reviewed.
3. Show me a plan of 8 lines or fewer, then wait for my "go". After that, work through the milestones without stopping, except for:
   - the stops marked **STOP**;
   - a build error you can't resolve after three attempts;
   - a decision that would contradict ORBIT_SPEC §1.
4. **There are no Figma frames for 3.1.** Build every screen from the existing components (cards, chips, sheets, the powder hero, steppers from the block sheet) in the same language as the evening flow. Show me Orbit dev screenshots at the end of each milestone.
5. All device checks go to **Orbit dev**. Update the real app only when I ask.
6. Run `scripts/check-public.sh` before every commit.

---

## 1. What this is

| Part | In one line |
|---|---|
| **F · Commitments** | Things that take hours every week. A one-minute pause before saying yes to a new one. |
| **G · Decisions** | What I chose, why, and how sure I was. A month later, how it went. |

Both exist to improve the quality of my choices, not to judge them. Two rules hold everywhere:
- **Nothing ever blocks a yes.** Orbit shows what I'm already carrying and says plainly when it doesn't fit. The choice stays mine.
- **No pressure, no reward for saying yes.** No XP for creating a commitment or a decision, no notifications, no counts of declined things, nothing on the widget.

---

## 2. Rules for this version

- **Private like the rest.** Commitments and decisions are never written to Google Calendar, Notion, logs or the widget. They're in `orbit.db`, so they're included in the encrypted backup and the laptop export automatically. Check that `tools/open_backup.py` exports the new tables as CSV.
- **Never deleted.** Finished, declined and reviewed items stay in history. There's no delete button.
- **Public repo:** invented data only, in seeds, previews, tests and screenshots. Use commitments like "Robotics club", "Weekend tutoring", "Hackathon: CityHack" and decisions like "Take the evening elective".
- **Fix from 3.0:** the debug seed and README use "Singh" as the sample name. Change it to "Asha", as ORBIT_3_SPEC §3.1 said.

---

## 3. Part F · Commitments

### 3.1 What a commitment is
Projects, clubs, hackathons, courses, roles and favours: anything that takes hours every week for a stretch of time. Not single tasks.

Table `commitments(id, title, hoursPerWeek: Float, startDate, endDate?, status` [ACTIVE | PAUSED | FINISHED | DECLINED | SLEEPING]`, gaveWay: String?, createdAt, statusChangedAt, lastReviewedAt?, decisionId?)`.

### 3.2 Entry points
- **Side menu:** "Commitments", after Phone.
- **Dump:** when a thought contains *hackathon, join, apply, register, volunteer, lead, organise, organize, signed up, sign up, role, club, coordinator, intern*, a quiet chip appears under it: **→ Commitment**. It opens the gate with the title filled in. The three existing triage buttons are unchanged.
- **Commitments screen:** "+ Something new" opens the gate.

### 3.3 The gate (one screen, about a minute)
A full screen with no nav bar, like the evening steps.

1. **What is it?** Title field.
2. **How much of your week?** A stepper in half hours (0.5–40 h), and **Until** (a date, or "Open-ended").
3. **"You're already carrying"** (the powder hero): the active commitments with their hours, then one line:
   - "About 14 h a week. Your calendar has around 22 h free next week."
   - Free time = the next 7 days, 09:00–22:00, minus calendar events and everyday blocks (`FreeGapFinder` + `EverydayPlacer`), rounded to the hour. With no calendar access, leave the second sentence out.
   - When the new hours would take the total past the free time: "That's more than the week has. Still your call." Information only, no warning styling.
4. **"What would give way?"** Chips: each active commitment, plus "Sleep", "Rest", "Coursework", and "Nothing, there's room". Optional; one or more. Saved in `gaveWay`.
5. **"If it started tomorrow, would you still say yes?"**
   - **Yes** (the orange button): creates it as ACTIVE, then a small sheet offers "Save this as a decision too?" with the title, choice and why already filled in (Part G). Skipping is fine.
   - **Let me sleep on it:** saved as SLEEPING. It comes back in the next evening's step 1 as one row: "Still want to say yes to *Weekend tutoring*?" **Yes** · **Not this time** · **Ask me tomorrow**. No notification.
   - **Not this time:** saved as DECLINED, kept in history. A calm line: "Kept, in case you want it later."

### 3.4 The Commitments screen
- **Header:** "COMMITMENTS" / "What your week holds".
- **Hero (powder):** "About 14 h a week across 4 things", and the same free-time line as the gate.
- **Active** list: title, hours a week, "until 15 Feb" or "open-ended". Tap to edit hours or dates, or to **Pause** or **Finish**.
- **Paused**, **Finished** and **Not this time** sections, collapsed. Any of them can be made active again.
- Every change of status or hours is kept (`commitment_changes(commitmentId, at, field, from, to)`) so history is honest.

### 3.5 Linking tasks (optional)
- The task edit sheet and Plan's candidate sheet get one optional chip row: **Part of**, listing active commitments. `tasks.commitmentId` (nullable).
- **`CommitmentHours`** (pure Kotlin): placed time per commitment = the length of its tasks' blocks on Shape over a period. Unplaced tasks don't count, and nothing is guessed.

### 3.6 Is it still worth it?
- Every 4 weeks per active commitment (from `startDate` or `lastReviewedAt`), the Week view shows one card, at most one a week, oldest first: "Still worth its 5 h a week?" plus, when tasks are linked, "About 11 h placed for it in the last 4 weeks." **Keep** · **Pause** · **Finish**.
- On screen only. Ignoring it is fine; it waits until next week.
- A commitment past its end date shows "Its end date has passed. Finish it?" with **Finish** · **Keep going** (asks for a new date or open-ended).

---

## 4. Part G · Decisions

### 4.1 Fields
Table `decisions(id, question, options: String?, choice, why: String?, expectation: String?, confidence: Int, reviewOn: LocalDate, createdAt, lockedAt?, outcome?` [AS_EXPECTED | PARTLY | DIFFERENTLY]`, reviewedAt?, commitmentId?)`.
- **Required:** the question ("Take the evening elective?"), the choice, and confidence (a slider from 50% to 95% in steps of 5, labelled "a coin flip" at 50% and "very sure" at 95%).
- **Optional:** options considered, why, and what I expect to happen ("What would make this a good call?").
- **Review date:** chips 2 weeks · 1 month (default) · 3 months, or a date.

### 4.2 Entry points
- **Side menu:** "Decisions", after Commitments.
- **Dump:** a quiet chip **→ Decision** when a thought contains *should I, decide, deciding, choose, choosing, or not, whether*. Opens the form with the thought as the question.
- From the gate's "Yes" (3.3), already filled in.

### 4.3 Locking
- The entry can be edited for **24 hours**, then `lockedAt` is set and the original words can't change. This is what makes the review honest.
- After that, **"Add a thought"** appends a dated note below it: `decision_notes(decisionId, at, text)`.

### 4.4 The review
- **When it's due**, it appears in the evening flow's step 1, after the task rows: at most **one per evening**, oldest first, never in Short night, never as a notification.
- It shows my original words: the question, my choice, why, what I expected and how sure I was. Then: "How did it go?" **As expected** · **Partly** · **Differently**, and one optional line: "What did you learn?" (saved as a note).
- **Not tonight** moves it to the next evening. Several due reviews never pile up on one evening.
- A review gives **+10 XP**, once per decision (key `decision:<id>`). Creating a decision gives nothing.

### 4.5 Calibration (`Calibration`, pure Kotlin)
- On the Decisions screen, once there are **10 reviewed decisions**. As expected = 1, Partly = 0.5, Differently = 0.
- Group by confidence into bands: 50–65%, 70–80%, 85–95%. For each band with at least 3 decisions: "When you felt about 75% sure, it went as expected about 6 times in 10 (8 decisions)." Always show the counts.
- Below 10: "7 more reviewed and Orbit can show how your confidence compares."
- Shown once on the empty state and under calibration: "This is about how you decide, not about being right. Good choices can turn out badly, and the reverse."
- No overall score, no grade, and never phrased as "overconfident". Plain words only: "felt about 75% sure, went as expected about 60% of the time".

### 4.6 The Decisions screen
- **Header:** "DECISIONS" / "How your choices turned out".
- **Hero (powder):** calibration, or the "N more" line.
- **Waiting for a review:** each with "Review on 22 Jan". Tap to review early.
- **Reviewed:** most recent first, with the outcome chip. Tap to see the whole entry and its notes.

---

## 5. Data (migration 5 → 6, additive)

- New tables: `commitments`, `commitment_changes`, `decisions`, `decision_notes`.
- `tasks` += `commitmentId` (nullable).
- `Migrations.ALL` gets `M5_6`, written from the exported schema like `M4_5`. A migration test must show that every v5 row survives.
- No changes to `wellbeing.db`.

---

## 6. Tests

**Unit tests (JVM, invented data only):**
- **`CommitmentLoad`:** total hours of active commitments, paused and finished excluded; free hours from a fixture week with events and everyday blocks; the over-capacity line.
- **`CommitmentHours`:** only placed blocks count; blocks across the 04:00 boundary; a task moved between commitments.
- **Review timing:** due every 4 weeks, at most one card a week, oldest first; end date passed.
- **Dump chips:** both word lists, case and punctuation, a thought that matches both (show both chips), and no match.
- **Decision lock:** editable at 23:59, locked at 24:00; notes append and never change the original.
- **Review queue:** one per evening, oldest first, Not tonight moves it, skipped in Short night.
- **`Calibration`:** 9 vs 10 reviews, half credit for Partly, band minimums, rounding.
- **XP:** a review awards +10 once; creating gives nothing.

**Manual bug pass:**

| # | Scenario | Expected |
|---|---|---|
| 1 | Gate with no calendar access | No free-time sentence; everything else works |
| 2 | Hours over the free time | One plain line; Yes still works |
| 3 | Sleep on it, then open the evening | One row in step 1; no notification |
| 4 | Two decisions due on the same day | One tonight, one tomorrow |
| 5 | Edit a decision after 24 h | Original locked; "Add a thought" works |
| 6 | Backup, restore on Orbit dev, laptop export | New tables present and readable as CSV |
| 7 | Font scale 1.3 on the gate and both screens | Nothing clipped |
| 8 | Visual audit | One powder hero, at most one orange, no red |
| 9 | `scripts/check-public.sh` | Passes; no real names in seeds, previews or README |

---

## 7. Milestones (commit after each)

- **W0 · Data and logic:** migration 5 → 6, entities, DAOs, `CommitmentLoad`, `CommitmentHours`, `Calibration`, the review queue, the dump word lists, all with tests. The "Singh" → "Asha" fix. **Done when** all tests pass.
- **W1 · Commitments:** the gate, the Commitments screen, the dump chip, Sleep on it in evening step 1, task linking, the Week view card. **STOP** and show me the gate on the phone before W2.
- **W2 · Decisions:** the form, locking and notes, the review in evening step 1, the Decisions screen, calibration, the dump chip, and the link from the gate.
- **W3 · Bug pass:** section 6, README section for 3.1 (Orbit dev screenshots, invented data), version 3.1 (versionCode 4, versionName "3.1").

---

## 8. Not in 3.1
- No reminders or notifications for either feature.
- No AI suggestions about what to decide or drop.
- No sharing or export beyond the existing backup.

---

## 9. Edits to existing files

- **`docs/ORBIT_3_SPEC.md` §9 and §10:** add one line under each heading: "Built in 3.1. See docs/ORBIT_3_1_SPEC.md, which replaces this section where they differ."
- **Evening step 1 (ORBIT_3_SPEC §7):** after the task rows, add at most one Sleep-on-it row and at most one decision review.
- **Drawer:** Commitments and Decisions after Phone.
- **XpRules:** `DECISION_REVIEW = 10`, key `decision:<id>`.
- **`CLAUDE.md`** (local only): "3.1 addendum: docs/ORBIT_3_1_SPEC.md. Commitments and decisions never block a yes, never notify, never sync."
