# Orbit — personal Android app (Kotlin + Compose)

Full spec: docs/ORBIT_SPEC.md (read §1 and §4 before any UI work). Figma: https://www.figma.com/design/qnVdIo12tFyUCWLpYyPrJ4 (node IDs in spec §3).
Daily log addendum: docs/DAILY_LOG_SPEC.md (L1–L4, sleep score, auto anchors). Auto can only add; the log never judges.
Quick capture addendum: docs/QUICK_CAPTURE_SPEC.md (Q1–Q6). One tap, then talk; pausing saves; a thought is never lost; locked = write-only. Device findings that override it: docs/notes/quick-capture-spike.md (e.g. `android:showWhenLocked` must be in the manifest).
Calendar addendum: docs/CALENDAR_SPEC.md (C1–C6). Orbit only writes to the Orbit calendar, only when I tap. Dashed = suggestion; Google colours are bars/dots only; a clash is a note, never a warning.

## The one rule
Never make the user feel unproductive. No streak resets, penalties, negative XP, countdowns, "overdue"/"at risk", red, badges or confetti. Missed task = moves on quietly. Rest day = part of the rhythm. Max 2 notifications per evening, quiet 22:00–07:30, every nudge has "Not tonight". Day boundary 04:00.

## Design rules
Warm paper only (no dark mode, no dynamic color). ~90% paper/umber, <8% powder, ~2% orange. One powder hero per screen, at most one orange element. White cards on paper, no borders (border = selected). Serif (Fraunces) for personal moments, Instrument Sans for UI, Geist Mono for numbers. All values come from OrbitTheme; never hard-code colors/dp/sp in screens. Copy lives in strings.xml.

## Commands
Neither adb nor java is on PATH here: `export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"` before gradle (with `-q` a missing JAVA_HOME fails silently and leaves a stale APK), and adb is `$LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe`.
./gradlew assembleDebug · adb install -r app/build/outputs/apk/debug/app-debug.apk · ./gradlew testDebugUnitTest · adb exec-out screencap -p > screenshots/x.png

## The real app is in daily use
`com.gurnoor.orbit` on the phone holds real data. Never test in it: no seeding, clearing, test settings, uninstall or `pm clear`. All on-device checks go to Orbit dev: `./gradlew assembleDev` · `adb install -r app/build/outputs/apk/dev/app-dev.apk` (`com.gurnoor.orbit.dev`, separate data). Update the real app only when asked, via `install -r`.

## Workflow
After each screen: build → install → screenshot → compare with the Figma frame → fix drift. Domain logic (DayClock, PlanSizing, NudgePolicy, XpRules, DropPicker) is pure Kotlin with unit tests. Commit per milestone. Never commit screenshots (screenshots/ is gitignored); ask the user first if one seems worth adding.
