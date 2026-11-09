# (l) Quick capture — the lock-screen boundary

**Reachable while locked:** only the capture sheet, and in it only: adding one thought, seeing *that* thought, Undo (deletes that thought). Nothing else.
- No chip and no calendar write while locked. A parsed time becomes `LaterNote` and sets `calendarOfferPending`; C1 asks next time the Dump tab opens.
- There is no button, link or intent from the sheet into `MainActivity`. "Allow mic" (which would need a permission dialog) is replaced by `Blocked(MIC_NEEDS_SETUP_LOCKED)` with a "Type instead" button.
- The sheet's dependencies are a `CaptureContainer` exposing `add`, `delete(id)`, calendar add/undo for its own item, and settings reads. It has no inbox/notes/plans accessor, so the write-only rule is structural, not just a UI promise.

**Before first unlock.** Room and DataStore live in credential-encrypted storage. Nothing is `directBootAware`, so SystemUI can't bind the tile before the first unlock. As a safety net the activity checks `UserManager.isUserUnlocked` first and shows `Blocked(NOT_UNLOCKED_SINCE_BOOT)` without touching the container. The tile calls `unlockAndRun` in that case.

**Locked state source.** `KeyguardManager.isKeyguardLocked`, re-read in `onResume`. Debug "Open capture as if locked" forces it for screenshots.

**Keyboard.** Samsung Keyboard shows a clipboard button over the lock screen. That's Samsung's UI, not Orbit's, and Orbit can't hide it; noted as outside Orbit's boundary.

**Write-only guarantee checked by:** the Compose locked-rendering test (no chip, `LaterNote`, write-only line) and bug-pass row 4.
