# (a) Nudge scheduling: reboots, time changes, quiet hours

**Goal.** Up to three gentle notifications a day (20:00 evening, 21:30 follow-up, 07:30 morning brief, all settable). There is no exact-alarm permission, no foreground service and nothing during quiet hours (22:00–07:30 by default).

**One alarm at a time.** `NudgeScheduler` keeps a single pending `AlarmManager.setWindow(RTC_WAKEUP, start, length, …)` alarm for the *next* slot. When it fires, `NudgeReceiver`:
1. runs the day rollover (it may be the first code to run after 04:00);
2. asks `NudgePolicy.decide(kind, now, settings, state)` whether to post;
3. posts the notification, or does nothing;
4. always asks `NudgePolicy.nextAlarm(now, settings)` for the following slot and schedules it.

Because each fire schedules the next one, the chain is self-healing. Every app start and every settings change also calls `NudgeScheduler.reschedule()`, so editing a time takes effect immediately.

**Inexact windows and quiet hours.** `setWindow` may deliver up to 10 minutes late. `NudgePolicy.windowLength(slot)` shrinks the window so it ends before quiet hours begin (a 21:55 follow-up gets a 4-minute window, so the latest delivery is 21:59). The policy also re-checks quiet hours against the *actual* fire time, so a late delivery is dropped rather than shown at 22:03. Quiet hours are the half-open range `[start, end)`, so the 07:30 brief is allowed when quiet hours end at 07:30. A range that crosses midnight is handled.

**Decisions (pure, unit-tested).**
- Evening: tomorrow is not planned, tomorrow is not skipped ("Not tonight"), and fewer than 2 have been sent this evening.
- Follow-up: enabled; tomorrow still not planned; no "Not tonight"; the evening nudge was posted and not swiped away; fewer than 2 have been sent.
- Morning: a plan exists for logical today, and the brief hasn't been sent yet for that date.

"Evening" is keyed by the plan date (logical today + 1), so a 00:30 action still belongs to the same evening.

**State.** The per-evening state lives in DataStore, keyed by the plan date: sent count, evening dismissed, morning sent. The "Not tonight" choice is saved as `DayPlan.skippedAt` on tomorrow's row, so it survives a process kill. The notification's delete intent records "dismissed". "Not tonight" (from the notification or the Plan screen) and "Set tomorrow" both clear any visible evening notification and reschedule, which skips the follow-up.

**Reboots and clock changes.** Alarms are wiped on reboot, and they're wall-clock based. `BootReceiver` listens for `BOOT_COMPLETED`, `TIME_SET`, `TIMEZONE_CHANGED` and `MY_PACKAGE_REPLACED` and simply calls `reschedule()`. Since the policy recomputes everything from "now" and the stored state, there is nothing else to repair. If the device was off over a slot, that slot is skipped, never replayed late.
