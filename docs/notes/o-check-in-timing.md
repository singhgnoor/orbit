# (o) Check-in timing without a foreground service

ORBIT_3_SPEC §8.5. Goal: one quiet question when a check-in app (Instagram at first) has been in front for 15 minutes in one stretch, without a permanent notification and without waking a sleeping phone.

## One non-waking alarm
- A single `AlarmManager` alarm of type **`ELAPSED_REALTIME`** (not `_WAKEUP`). A sleeping phone isn't woken: the alarm is delivered the next time the phone is awake, which is exactly when a check-in could matter.
- With the exact-alarm permission it's `setExactAndAllowWhileIdle`'s non-waking sibling `setExact(ELAPSED_REALTIME, …)`. Without it, `setWindow(…, 60 s)`, and Settings → Phone says check-ins may come late.
- The same `PendingIntent` (request code fixed, `FLAG_UPDATE_CURRENT`) means there is only ever one alarm.

## The tick (`CheckInReceiver`)
1. Run `UsageCollector.collect()` (cheap: the 10-minute overlap read).
2. Rebuild the current stretch from the last hour of events (`SessionBuilder`).
3. `CheckInPolicy.decide(now, currentStretch, earlierCheckIns, settings)` returns:
   - **Post**: notify, store a `check_ins` row with reply `NONE`, then tick again in 10 minutes;
   - **WaitUntil(t)**: a check-in app is in front but under the limit. Alarm at exactly `t`, the moment the stretch reaches the limit;
   - **Nothing**: tick again in 10 minutes.
4. Because the idle tick (10 min) is shorter than the shortest limit (10 min, default 15), any stretch that reaches the limit was seen by a tick before it got there, so the exact alarm for its mark was set and nothing is missed.

## Policy (`CheckInPolicy`, pure Kotlin)
- Post only if the app is a check-in app, it's **still in front now** (left the app → nothing), and the stretch is ≥ the limit (14:59 → wait, 15:00 → post).
- Once per stretch: no post if a check-in already exists for this stretch's start.
- At least 45 minutes since the last check-in, and at most 4 per day (04:00 boundary). If the spacing blocks, `WaitUntil(last + 45 min)`.
- Quiet hours (22:00–07:30): at most one a night, posted **silently** (no sound, no vibration).
- Its own channel, "Phone check-ins", outside the two-per-evening cap for plan nudges. Lock-screen visibility is private, and the public version doesn't name the app.

## Re-arming
`BOOT_COMPLETED`, `TIME_SET`, `TIMEZONE_CHANGED`, `MY_PACKAGE_REPLACED` (the existing `RescheduleReceiver`) and every app open call `CheckInScheduler.arm()`. With usage access off, or no check-in app switched on, nothing is armed.

## What can make it late
- No exact-alarm permission: `setWindow` lets Android batch it by up to a minute or more.
- Samsung's battery optimisation ("Optimised"/"Restricted") defers alarms for apps it puts to sleep. One calm screen explains "Unrestricted".
- Android writes usage events with a short delay. If the RESUMED event isn't there yet when a tick runs, the stretch is picked up on the next tick.

The spike in V1 measures the real delay on the phone across 10 tries, and what happens after 3 hours idle.
