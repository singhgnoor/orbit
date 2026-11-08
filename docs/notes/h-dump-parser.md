# (h) DumpParser: grammar and how ambiguity resolves

Pure Kotlin, on-device, no ML Kit. Signature: `parse(text, now: LocalDateTime, dayClock): ParsedDump?`. The text is lower-cased into a working copy, and each rule below **claims a character span** when it matches. Later rules can't reuse claimed spans, which is what stops "CS203" from becoming 20:03 or "14 nov" from becoming 14:00. All patterns use word boundaries (`\b`), so "mon" never matches "month" or "money".

**Pass order** (most specific first):
1. **Ranges:** `from? T (-|–|to) T`, e.g. "2-4", "2 to 4pm", "from 14:00 to 15:30". Bare hours are allowed here because the range shape makes the intent clear.
2. **Times:**
   - `at H`, `at H:MM`, `at HHMM` (4 digits only after "at"/"from", so "2026" is never a time);
   - `H(am|pm)`, `H:MM(am|pm)?`, `HH:MM`;
   - `noon`, `midnight`;
   - the part-of-day words morning 09:00 · afternoon 14:00 · evening 18:00 · night/tonight 21:00, used only when no clock time exists.
3. **Dates:**
   - `day after tomorrow` (before `tomorrow`) · `tomorrow|tmrw` · `today|tonight`;
   - `(this|next)? <weekday>`, with full names and the short forms mon/tue(s)/wed/thu(r)(s)/fri/sat/sun;
   - `on? D <month>` · `<month> D` · `D/M` (day/month, Indian order). Month names count only next to a day number, so "may" the verb stays text.
4. **Durations:**
   - `N min|mins|m`;
   - `N(.N)? h|hr|hrs|hour|hours`;
   - `an hour` = 60 · `half an hour` = 30.
5. **Kind words** (looked up in the whole text, not claimed):
   - MARKER: quiz, test, exam, midsem, endsem, viva, presentation, class, lecture, lab, contest, round, interview;
   - BLOCK: deep work, focus, study, work on, practice, gym, call, meet, meeting;
   - DEADLINE: by, due, submit, deadline, before. DEADLINE only counts when the word **precedes the date span**, and when it does it beats MARKER.

**No date and no time → `null`.** A duration alone doesn't count.

**Ambiguity rules:**
- **Hour without am/pm:** a bare 1–7 → PM, 8–11 → AM, 12 → noon. The same applies to `H:MM` written without a leading zero ("7:30" → 19:30). A leading zero or an hour ≥ 13 is read as 24h ("07:30", "14:00").
- **"tonight":** 8–11 → PM ("tonight at 11" → 23:00). 1–3 → after midnight, 01:00–03:00, which is still the same DayClock day.
- **Range end without am/pm:** inherits the start's half. If the end ≤ start, the end moves +12 h ("11-1" → 11:00–13:00). A suffix on the end alone applies to both ends ("2 to 4pm").
- **DayClock day:** "today" = `dayClock.today(now)`. At 01:30, "today at 2" → 14:00 of the current DayClock day. A time already passed with no explicit day stays today; the sheet just shows it and nothing auto-shifts. A clock time before the 04:00 boundary is stored as the logical date, and `startDateTime()` adds +1 calendar day.
- **Weekdays:** a weekday name that is today → today. Otherwise the next occurrence. "next <wd>" = that occurrence + 7 ("next tue" on a Tuesday → +7).
- **Dates without a year:** this year, unless the date is before today, in which case next year.
- **Date missing but time present:** today.

**Result:**
- **Kind:**
  - any DEADLINE → DEADLINE;
  - else a MARKER word → MARKER;
  - else a BLOCK word → BLOCK;
  - else BLOCK when a time exists, MARKER otherwise.
- **All-day:** MARKER with a date and no time.
  - Calm choice: a BLOCK with no time also becomes an all-day marker, since inventing a time would be a guess. C2 lets the user give it one.
- **Duration:**
  - explicit, or range length;
  - else `defaultBlockMinutes` for BLOCK, 60 for a timed MARKER;
  - null for all-day and DEADLINE.
- **`colorKind`** (first match wins):
  1. DEADLINE;
  2. deep work/focus/study → FOCUS;
  3. quiz/test/exam/midsem/endsem/viva → EXAM;
  4. contest/round/codeforces → CONTEST;
  5. class/lecture/lab → CLASS;
  6. call/meet/meeting followed by a word → PEOPLE;
  7. otherwise PERSONAL.
- **Title:**
  - remove the claimed spans, then the filler "at/on/for/from/by" left at span edges;
  - collapse spaces and trailing punctuation;
  - capitalise the first letter ("deep work 90 min today at 2" → "Deep work");
  - keep DEADLINE verbs ("Submit CS203 report");
  - if nothing is left, use the original text.
- **Confidence:**
  - HIGH when a date and a time are both explicit;
  - MEDIUM when one is inferred;
  - LOW for date-only non-marker text.
  - The sheet appears for all of these; "Not now" is always one tap away.

**Tests:** a table of 30+ cases, including every spec-board example plus the edge cases above (word boundaries, 4-digit numbers, "11-1", "tonight at 1", year rollover, day-of-week = today).
