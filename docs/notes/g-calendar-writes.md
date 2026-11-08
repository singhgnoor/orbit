# (g) Calendar writes: Orbit calendar, colour keys, reminders, sync, undo

**Where Orbit writes.** Only to `orbitCalendarId`: a `com.google` calendar with `CALENDAR_ACCESS_LEVEL >= CONTRIBUTOR (500)`. A Google calendar can't be created through `CalendarContract` (a LOCAL calendar never syncs), so the user creates "Orbit" on the web. On first read, a writable calendar whose display name is exactly "Orbit" is preselected and Settings says so once. Without one, reading works and every write offer is hidden. *Device check (2026-11-09): no "Orbit" calendar exists yet; three writable Google accounts are synced.*

**Interfaces.** `CalendarWriter` (insert / update / delete / insertRecurring) and `DayReader`, each with a real `ContentResolver` implementation and a `Fake…` one, switched by the debug "Use fake calendar" toggle. Screens never touch the provider directly.

**Insert (as the app, never as a sync adapter).**
- Timed: `CALENDAR_ID`, `DTSTART`, `DTEND`, `EVENT_TIMEZONE` = device zone, `TITLE`, `DESCRIPTION` = "Added from Orbit".
- All-day: `ALL_DAY=1`, UTC-midnight bounds, `EVENT_TIMEZONE = "UTC"`. The provider rejects any other zone for all-day events; this is the one deviation from §5.6, and it's required by the platform.
- Recurring (timetable): `DTSTART`, `DURATION = "P<n>S"` (no `DTEND`, which the provider requires for recurring rows), `RRULE = FREQ=WEEKLY;UNTIL=<semester end>T235959Z`.
- Then save the `OrbitEvent` ledger row (event id, calendar id, times, kind, colour key, source, sourceRef).

**Colour keys.** Before writing, look up `Colors` for the calendar's `ACCOUNT_NAME`/`ACCOUNT_TYPE`, with `COLOR_TYPE = COLOR_TYPE_EVENT` and `COLOR_KEY = key`. If the row exists, set `EVENT_COLOR_KEY`. If not, omit it and the calendar colour shows. *Device check: the Google account exposes keys 1–11.* The stored `COLOR` values there are Google's legacy pastel palette (key 1 = `#A4BDFC`), not the modern palette. So when **reading**, an event whose `EVENT_COLOR_KEY` is one of our seven keys is drawn with the matching `cal/*` token. `DISPLAY_COLOR` is used only for keyless events or other keys (e.g. Tomato from another app: the user's data, shown as a bar). The result: Orbit agrees with the Google Calendar app.

**Sync.** After every write, call `ContentResolver.requestSync(account, CalendarContract.AUTHORITY, {EXPEDITED, MANUAL})` for the calendar's account. Provider writes are local and succeed offline (airplane mode). The sync adapter pushes them later, and there's no error UI.

**Reminders.** First pass: no `Reminders` row. CM2 verifies on the device by inserting a test event, requesting sync, waiting, then querying `Reminders` for that event id. If Google's adapter writes the calendar's default notification back, we keep it that way. If not, we insert one `METHOD_ALERT` row (`fallbackReminderMinutes`; 30 for EXAM markers with a time). *Result: recorded here after CM2.*

**No duplicates, double taps.** Each source has a stable `sourceRef` (`dump:<id>`, `task:<id>`, `cf:<id>`, `slot:<id>`). Writes run through one `Mutex`. Inside it, an existing ledger row for that `sourceRef` means **update** that event in place, never insert. The ViewModel also ignores taps while a write is in flight. Double-tap Add therefore yields one event.

**Update and delete.** Update goes by `calendarEventId`. If 0 rows are affected, the event is gone in Google: drop the ledger row quietly and clear the task/dump link. Never recreate. Undo = delete `Events/<id>` (as the app, so the provider marks it deleted and syncs the deletion), then remove the ledger row and restore the dump item / task fields. The undo snackbar holds the ledger id.

**Reconcile (moved or deleted in Google).** When the reader refreshes, ledger rows for the day that are missing from Instances are checked against `Events/<id>`. If the row is absent or `DELETED=1`, drop it. If it was moved to another time or day, update the ledger and the task's `scheduledStart/End`. Times are stored as instants, so a time-zone change only re-renders and the ids keep dedupe intact.

**Testing safety.** Instrumented tests run with `testBuildType = "dev"`, so the test APK targets `com.gurnoor.orbit.dev`, never the real app. They're driven by `am instrument`, never `connectedAndroidTest`. They use a LOCAL test calendar created with `CALLER_IS_SYNCADAPTER` and delete it afterwards. Only the CM2 debug-button check writes to the real Google "Orbit" calendar (from the dev app), and every such event is undone right away.
