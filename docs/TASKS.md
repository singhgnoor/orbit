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
- [ ] Dump (04): capture, tags, voice, triage
- [ ] Notes (08): search, filters, pinned/recent, editor with autosave

## M4 · Rhythms & treats
- [ ] Week strip, habit tiles, check-ins, rest days
- [ ] Intentions hero, treats + redemption (spendable vs lifetime XP)

## M5 · Widget
- [ ] Glance 4×2 widget + 30-min refresh

## M6 · Calendar
- [ ] CalendarContract read, calendar picker, sections on 01/02/06

## M7 · Notion
- [ ] Token + DB id, test connection, 6-hourly pull into Plan candidates

## Final pass
- [ ] Screenshots vs Figma, drift fixes, tests, README
