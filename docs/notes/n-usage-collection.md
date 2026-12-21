# (n) Usage collection: cursor, overlap, gaps and sessions

ORBIT_3_SPEC §8.1–8.3. Everything here lives in `com.gurnoor.orbit.wellbeing`, which has no network code and never logs (`PrivacyGuardTest` enforces both).

## Where it's stored
A separate Room database, `wellbeing.db`, opened with an **absolute path** under `context.noBackupFilesDir`. `Room.databaseBuilder(ctx, …, File(noBackupFilesDir, "wellbeing.db").absolutePath)` works because `ContextImpl.getDatabasePath(name)` returns `name` as-is when it starts with `/`, so the file lands at `/data/data/<pkg>/no_backup/wellbeing.db`. Android backup skips `no_backup` by design, and cloud backup is off anyway. The local encrypted backup (q) includes it. Nothing is ever deleted, and migrations stay additive.

## Raw events, kept forever
`usage_events(ts, type, appId, classId)` with `UNIQUE(ts, type, appId, classId)`, where `classId = 0` means "no class". Every event type Android reports is kept, including screen, keyguard, shutdown, standby and configuration events, because a better algorithm later can only use what was kept. Package and class names are interned in `usage_apps` and `usage_classes`. `usage_apps` keeps the label after an app is uninstalled.

## The cursor and the overlap
`UsageCollector.collect(now)`:
1. `cursor = max(ts)` of stored events, or `null` on the first run.
2. Query `[cursor − 10 min, now + 1 day]`. The first run asks for everything (`now − 30 days`), and Android returns what it still has, usually a few days.
3. Drop events stamped after `now`. Some phones file events into a future bucket after the clock was wrong. They come back on a later read once they're in the past, so nothing is lost.
4. Insert with `IGNORE`. The overlap re-reads up to 10 minutes of events, and the unique key makes that free. That overlap is the safety margin: events Android writes late (it buffers) are still picked up.

## Gaps and coverage
`usage_coverage(from, to)` records the periods Orbit really has events for, so screens can say "no data" instead of showing zero.
- If a read returns events and none is at or before the cursor, Android has already dropped what came after the cursor: there's a **gap** `(cursor, oldest returned)`, and coverage restarts at the oldest event.
- Otherwise coverage extends from the cursor to `now`.
- Coverage intervals are merged when they touch. While usage access is off, nothing is read; if Android still has the events once access is back, the gap closes by itself, and if not, it stays recorded.

## Time zones
`usage_offsets(ts, zoneId, offsetMinutes)` gets a row when the zone or offset differs from the last one, checked on every collect and on `TIMEZONE_CHANGED`. Days are cut at the 04:00 boundary in the zone that applied at that moment.

## Sessions (`SessionBuilder`, pure Kotlin)
- An app is **in front** from `ACTIVITY_RESUMED` until none of its resumed activities is left (`ACTIVITY_PAUSED`/`ACTIVITY_STOPPED` per class). In split screen two apps can be in front at once.
- `SCREEN_NON_INTERACTIVE`, `KEYGUARD_SHOWN` and `DEVICE_SHUTDOWN` end every open session. `DEVICE_STARTUP` drops any state left from before a reboot. A **missing pause** is closed by the next one of these, or when another activity of the same app resumes after it.
- Home screens (resolved through the `HOME` intent), Orbit itself, `com.android.systemui` and `android` aren't apps.
- A **stretch** joins sessions of the same app separated by ≤ 60 s. Its length is the sum of its sessions, so time away isn't counted (59 s joins, 61 s doesn't).
- **Per day** (04:00 boundary): screen time is the *union* of sessions (split screen counts once); per-app time and opens (stretches started that day); unlocks (`KEYGUARD_HIDDEN`); the longest stretch; drift (time in Drift apps, minus stretches answered "Chatting"); first and last use; and use after the confirmed bedtime (or 00:00) until 04:00.
- Sessions and days are **derived**. They're rebuilt for the days a collect touched (the last 2), and can be rebuilt over the whole history.

## When it runs
On app open, on every check-in tick (o), and every 6 hours through WorkManager. `<queries>` for `MAIN/LAUNCHER` lets Orbit read app labels on Android 11+.
