# Orbit — build checklist

## M0 · Foundation
- [x] Version catalog, package `com.gurnoor.orbit`, minSdk 29
- [x] Fonts bundled (Fraunces, Instrument Sans, Geist Mono — static instances)
- [x] OrbitTheme: colors, type, spacing, shapes, ripple
- [x] Components + previews (NavBar, SectionHeader, TaskRow, HabitTile, Button, HeroCard, Chip, OrbitRing, icons)
- [x] Brand: adaptive/themed launcher icon, splash AVD, intro overlay

## M1 · Evening ritual
- [x] Room + DataStore + AppContainer
- [x] DayClock, PlanSizing, NudgePolicy, XpRules (+ tests)
- [x] Plan tomorrow (02)
- [x] Evening wind-down (09)
- [x] Notifications 20:00 / 21:30 / 07:30, actions, boot/time receivers
- [x] First-run onboarding (name + notification permission)
- [x] Settings + debug panel

## M2 · Today
- [x] Today (01), Fresh start (06), A little something (07)
- [x] XP + levels, completion animation + haptic, edit sheet, rollover

## M3 · Brain dump + Notes
- [x] Dump (04): capture, tags, voice, triage
- [x] Notes (08): search, filters, pinned/recent, editor with autosave

## M4 · Rhythms & treats
- [x] Week strip, habit tiles, check-ins, rest days
- [x] Intentions hero, treats + redemption (spendable vs lifetime XP)

## M5 · Widget
- [x] Glance 4×2 widget + 30-min refresh

## M6 · Calendar
- [x] CalendarContract read, calendar picker, sections on 01/02/06

## M7 · Notion
- [x] Token + DB id, test connection, 6-hourly pull into Plan candidates

## Final pass
- [x] Screenshots vs Figma, drift fixes, tests, README

## Calendar addendum (docs/CALENDAR_SPEC.md)
- [x] CM1 · Data + domain: Room 2→3 (additive), DataStore keys, DumpParser (39-row table), FreeGapFinder, SlotSuggester, OverlapAdvisor, ColourPicker, ContestFeed + tests
- [x] CM2 · Calendar plumbing: explainer, DayReader/CalendarWriter (provider + fake), reminder verified on device, instrumented provider tests
- [x] CM3 · Day-aware screens: DayTimeline/TimelineEvent/AllDayStrip, C3 Plan + C4 Today, Big 3 times, contests, CM2/CM3/CM5 motion
- [x] CM4 · Dump → calendar: CalendarSheet, C1, C2, inbox "On calendar", undo, CM1/CM4 motion
- [x] CM5 · Settings → Calendar (C5), Set up my week (C6), gradual Remove all, §9 bug pass (docs/CALENDAR_REPORT.md)

## v3 · from daily use (docs/notes/m-blocks-and-todos.md)
- [x] Block sheet: any start and length for Big 3 blocks; move/resize/remove from the slot's time
- [x] To-dos as a separate checklist on Plan + Today, ✓ Done in Dump, Undo everywhere
- [x] Hold a candidate: Already done / Let it go

## Orbit 3.1 · Commitments and decisions (docs/ORBIT_3_1_SPEC.md)
- [x] W0 · Data and logic: migration 5→6, rules and tests
- [x] W1 · Commitments: the gate, the screen, dump chip, Sleep on it, Part of, Week card
- [x] W2 · Decisions: form, 24-hour lock, thoughts, evening review, calibration
- [x] W3 · Bug pass, README, version 3.1

## Orbit 4.0 · Plan your week (docs/ORBIT_4_SPEC.md)
- [x] 1 · Spec, week planner and tests, migration 10→11
- [x] 2 · Weekly rhythms in the sheet, on the Log and on Today
- [x] 3 · Your week: days, dragging, one calendar event per session
- [x] 4 · This week's things, Sunday's step, intentions that follow a rhythm
- [x] 5 · Bug pass, README, version 4.0
- [x] Emulator checks in Orbit dev: migration, all device tests, every new screen
- [ ] On the phone: real Google Calendar, how dragging feels
