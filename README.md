# Orbit

*A little more life, a little less chaos.*

Orbit is a personal Android app: one calm place for reminders, thoughts, plans and progress, replacing Notion, Google Calendar and paper notes. It's built for one phone and isn't for release.

The one rule: **never make the user feel unproductive.**
- Nothing resets and nothing is taken away.
- A missed task simply becomes a candidate for the next plan.
- Rest days count as part of the rhythm.
- There are at most two gentle nudges an evening, nothing during quiet hours, and every nudge has a "Not tonight".

## What's inside

| Screen | What it does |
|---|---|
| Today | Orbit ring, planned days (never resets), lifetime XP and level, "a little something", today's three, up next on the calendar |
| Fresh start | Shown when nothing was planned: pick one thing, or take the day as it comes |
| Plan tomorrow | The 8 PM ritual: energy check, empty head, choose up to three, Set tomorrow |
| Wind-down | Tomorrow's three, and how today felt |
| Rhythms & treats | Week strip, habit check-ins, rest days, weekly intention, treats paid for with spendable XP |
| Brain dump / Notes | Fast capture (type, or hold the mic and talk), triage into tomorrow, a task or a note; kept notes with search |
| Nudges + widget | 20:00 evening question, one 21:30 follow-up, 07:30 morning brief; a 4×2 home-screen widget |
| Settings | Times, quiet hours, day boundary (04:00), calendars, Notion, treats, and a debug panel in debug builds |

## Build and run

Requirements: Android Studio (it supplies JDK 25) and the Android SDK 37. The minimum supported Android version is 10 (API 29).

```bash
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell monkey -p com.gurnoor.orbit -c android.intent.category.LAUNCHER 1   # launcher start, so the animated splash plays
./gradlew testDebugUnitTest                                                 # domain unit tests
```

Debug builds include **Settings → Debug**:
- fire each nudge now;
- simulate the next day;
- seed the Figma sample data;
- clear all data.

## Where things live

- `docs/ORBIT_SPEC.md`: the full product and design spec (the source of truth).
- `docs/notes/`: design notes on nudge scheduling, the splash → intro handoff, and the 04:00 day boundary.
- `docs/TASKS.md`: the milestone checklist.
- `screenshots/`: device screenshots; `screenshots/figma/` holds the reference frames.
- Code in `app/src/main/java/com/gurnoor/orbit/`:
  - `ui/theme` holds the tokens and `ui/components` the shared building blocks;
  - `ui/screens` has one package per screen;
  - `domain` is pure Kotlin rules (DayClock, PlanSizing, XpRules, NudgePolicy, DropPicker);
  - `data` covers Room, DataStore, the repositories, the calendar and Notion;
  - `notify` holds the alarms and notifications, and `widget` the Glance widget.

## Privacy

Everything stays on the device. The only network call is the optional, read-only Notion pull, and the Notion token is stored only in the app's DataStore. There are no analytics and no crash SDKs.
