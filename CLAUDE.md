# Orbit — "everything revolving about me"

Personal Android-only productivity app for Gurnoor's own use (not for release).
Goal: build consistency in planning days — one hub instead of juggling Notion, Google Calendar and paper notes.

## Product scope
- **#1 priority:** reminders from 8 PM asking "Have you planned your next day?" — the app must pull itself open.
- Plan-tomorrow ritual (60-second plan, pre-filled from Calendar/Notion later).
- Habit tracker with reward/game-theory mechanics: streaks (break at 23:59), scarce freeze tokens, XP → levels → real-world rewards, weekly 7/7 contracts, "Orbit Drop" variable reward.
- Brain dump: fast capture + inbox triage.
- Hub that knows what's due, urgency and priority.
- Later: Notion database + Google Calendar sync.
- Escalating nudges: 20:00 / 22:30 / 07:30, plus a home-screen widget.

**Build order:** theme + components → 8 PM reminder + Plan tomorrow → Today → Habits → Brain dump → widget/notifications → integrations.

## Tech stack
Kotlin, Jetpack Compose, Material3 *heavily customised* (never default Material look), Room (local data), WorkManager/AlarmManager (nudges), Glance (widget). Single-activity, Compose Navigation.

## Design — read before touching UI
Figma: https://www.figma.com/design/qnVdIo12tFyUCWLpYyPrJ4 (page "Orbit — App (Warm paper)"; "00 · Foundations — Warm paper" is the source of truth for tokens). Ignore the "Archive · Dark fingerprint" page.

Must look hand-crafted and premium, **never AI-generated**. One theme only: **Warm paper** (light, off-white). No dark mode.

Rules:
- ~90% paper/umber neutrals, <8% powder blue, ~2% racing orange.
- Exactly ONE solid powder "hero" block per screen (Today: orbit ring card; Habits: weekly contract).
- Exactly ONE orange CTA per screen. Urgency = dark-orange text / thin orange border / pale orange wash — never big orange boxes.
- Cards: pure white on off-white paper, **no borders**. Borders only mean selected (powder) or at risk (orange).
- Serif for personal moments (greeting, titles, clock); sans for UI; mono for numbers.
- Done items fade to muted umber with strikethrough.

### Color tokens
| Token | Hex |
|---|---|
| bg/base (paper/50) | #FAF7F1 |
| bg/card | #FFFFFF |
| bg/card-raised (paper/100) | #F2EDE4 |
| line/hairline (paper/200) | #E6DFD3 |
| text/primary (umber/900) | #1C1A17 |
| text/secondary (umber/600) | #6B655C |
| text/muted (umber/400) | #9C958A |
| text/on-powder (powder/950) | #16302F |
| text/on-racing | #FFFFFF |
| text/racing (racing/700) | #C2410C |
| text/powder (powder/700) | #3E7A77 |
| accent/powder (powder/300) | #A8C9C8 |
| accent/powder-wash (powder/150) | #E3EEED |
| accent/racing (racing/500) | #F45B0B |
| accent/racing-wash (racing/100) | #FDE6D8 |
| accent/mist (powder/500) | #6FA9A5 |
| status/urgent / urgent-wash | racing/700 / racing/100 |
| status/done / done-wash | powder/700 / powder/150 |

### Layout
Spacing: 2xs 4 · xs 8 · sm 12 · md 16 · lg 20 · xl 24 · 2xl 32 · 3xl 40
Radius: sm 8 · md 12 · lg 16 · xl 20 (cards) · phone 28 · pill 999 · hairline stroke 1
Target frame: 412×917 dp.

### Type (Google Fonts, bundle in res/font)
Display/xl Fraunces Light 72 · Title/lg Fraunces 26 · Title/md Fraunces 22 · Title/sm Fraunces 17
Body/lg Instrument Sans 16 · Body/emphasis Instrument Sans SemiBold 15 · Body/strong Medium 14 · Body/md Regular 14
Caption Regular 12 · Label SemiBold 12 · Label/caps SemiBold 11, +8% tracking, uppercase · Mono/num Geist Mono Medium 13

### Components
Status bar · Nav bar (Today / Plan / Habits / Dump) · Section header · Task row · Habit tile · Button (Primary / Secondary / Calm) · Hero card (content slot).

### Screens
1. **Today:** powder hero with orange progress ring, Orbit Drop (white card, orange gift chip), Big 3, calendar.
2. **Plan tomorrow (8 PM):** pale-orange countdown, 3-step flow, single orange "Lock in tomorrow" CTA.
3. **Habits & rewards:** week strip, habit tiles (at-risk = orange outline), weekly contract as powder hero, XP shop.
4. **Brain dump:** capture, inbox triage.
5. **Triggers:** lock-screen notifications + home widget.

## Workflow
- Build: `./gradlew assembleDebug` · Install: `adb install -r app/build/outputs/apk/debug/app-debug.apk`
- Logs: `adb logcat` · Screenshot: `adb exec-out screencap -p > shot.png`
- After each screen: build, install, screenshot, compare against the Figma frame, fix visual drift before moving on.
- All colors/type/spacing come from theme tokens — no hard-coded hex or dp in screens.
