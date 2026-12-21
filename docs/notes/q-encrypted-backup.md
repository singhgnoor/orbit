# (q) Encrypted local backup: format and restore

ORBIT_3_SPEC §3.3. Cloud backup is off (`allowBackup="false"`, every domain excluded), so this is the only copy that survives an uninstall. It lives in a folder the user picks, on the phone's own storage.

## What goes in
A ZIP (deflated; encryption comes after compression) holding:
- `orbit.db`: the main Room database;
- `wellbeing.db`: the usage database, once it exists (V1+);
- `settings.json`: every DataStore preference as `{key: {"t": type, "v": value}}`, **without** `notion_token`;
- `manifest.json`: format version, app version, created-at, and each database's `user_version`.

## Snapshot consistency
For each database: `PRAGMA wal_checkpoint(TRUNCATE)`, then inside `beginTransaction()` (Android's default is EXCLUSIVE) copy the main file byte for byte, then end the transaction. No writer can run while the copy is made, and after the checkpoint the main file holds every committed page.

## The file format (`.orbitbak`, version 1)
```
header (43 bytes, plain):  "ORBITBK1" | u16 version=1 | u8 kdf=1 (PBKDF2-HMAC-SHA256)
                           | u32 iterations (≥ 600,000) | 16-byte salt | u32 chunkSize (1 MiB)
                           | 8-byte random nonce prefix
chunks:                    AES-256-GCM(chunk_i), 16-byte tag appended
```
- **Nonce** = nonce prefix ‖ u32 big-endian chunk index: unique per chunk, and the random prefix makes it unique per file even though the key is reused.
- **AAD** = the full header ‖ u32 index ‖ u8 final-flag. Changing the header, reordering chunks or moving the final marker all fail authentication.
- Every chunk but the last is exactly `chunkSize` plaintext bytes. The last is always shorter (possibly empty) and is sealed with final-flag 1. A reader that reaches EOF after a full, non-final chunk reports a **truncated** file. One flipped byte anywhere fails that chunk's tag.
- Wrong passphrase: the first chunk fails its tag. The reader can't tell that apart from damage, so the message covers both: "This passphrase doesn't open this backup."

## Keys
- `key = PBKDF2-HMAC-SHA256(passphrase, salt, 600,000, 32 bytes)` (javax `PBKDF2WithHmacSHA256`). About 1–2 s on the phone, once at setup.
- The derived key is wrapped by an Android Keystore AES-GCM key (`orbit_backup_wrap`, no user authentication, so the weekly worker can use it) and stored with its salt and iterations in `noBackupFilesDir/backup_key.json`. Weekly backups never ask.
- The passphrase is never stored. "If you forget this passphrase, nobody can open the backup, including Orbit."

## Writing, verifying, rotating
1. Snapshot → ZIP in `cacheDir` → encrypt straight into the picked folder as `orbit-backup-YYYYMMDD-HHMMSS.orbitbak.partial`.
2. Read it back, decrypt to `cacheDir`, open each database read-only and run `PRAGMA integrity_check`. Only `ok` counts.
3. Rename to `.orbitbak`. Only complete names count as verified backups.
4. Delete leftover `.partial` files, then keep the newest 4 `.orbitbak` files. Older ones go only after the new one is verified, and each file is a complete copy, so nothing is lost.
5. Temporary plain files in `cacheDir` are deleted in a `finally`.

The folder must come from `com.android.externalstorage.documents` (the phone's own storage). Cloud providers are refused with one line. Weekly runs go through WorkManager (`requiresCharging`, 7 days); **Back up now** runs the same code.

## Restore
1. Pick a `.orbitbak` file (SAF `OPEN_DOCUMENT`), enter the passphrase (or use the stored key when its salt matches the header).
2. Decrypt to `cacheDir`, check the manifest, run `integrity_check` on every database.
3. If the app already holds data (any task, dump item, log entry or XP event), first write an encrypted **safety copy** with the stored key into the same folder (or `noBackupFilesDir` if no folder is set). Then ask once.
4. Close Room, copy the databases over (removing `-wal`/`-shm`), write settings back (keeping this phone's Notion token, backup folder and key), and restart the process. Room migrates an older `user_version` on open as usual.

## Laptop: `tools/open_backup.py`
Same format, `cryptography` only. It writes a plain folder with both databases, one CSV per table and `settings.json`. It refuses an output path inside a git repository or a OneDrive, Dropbox or Google Drive folder. Its test opens a dummy backup made by the app.
