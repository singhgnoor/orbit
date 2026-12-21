#!/usr/bin/env python3
"""Open an Orbit backup (.orbitbak) on a laptop and write a plain folder.

    python tools/open_backup.py orbit-backup-20261222-014432.orbitbak  ~/OrbitBackups/2026-12-22

The output folder gets both SQLite databases, one CSV per table and settings.json.
Works offline. One dependency: `pip install cryptography`.

The copy on the phone stays encrypted, because other apps can read shared storage. The plain
copy this writes is yours to keep safe: the script refuses to write inside a git repository
or a OneDrive, Dropbox or Google Drive folder, so it can't end up somewhere that syncs.

Format: docs/notes/q-encrypted-backup.md (the same bytes Orbit's BackupFormat.kt writes).
"""
from __future__ import annotations

import argparse
import csv
import getpass
import hashlib
import io
import json
import os
import sqlite3
import struct
import sys
import zipfile
from pathlib import Path

MAGIC = b"ORBITBK1"
HEADER = struct.Struct(">8sHBI16sI8s")  # magic, version, kdf, iterations, salt, chunk size, nonce prefix
TAG = 16
SYNC_MARKERS = ("onedrive", "dropbox", "google drive", "googledrive", "my drive", "icloud drive", "iclouddrive")


class BackupError(Exception):
    pass


def derive_key(passphrase: str, salt: bytes, iterations: int) -> bytes:
    return hashlib.pbkdf2_hmac("sha256", passphrase.encode("utf-8"), salt, iterations, 32)


def read_header(data: bytes):
    if len(data) < HEADER.size:
        raise BackupError("That isn't an Orbit backup.")
    magic, version, kdf, iterations, salt, chunk, prefix = HEADER.unpack_from(data)
    if magic != MAGIC:
        raise BackupError("That isn't an Orbit backup.")
    if version != 1 or kdf != 1:
        raise BackupError("This backup was made by a newer Orbit. Update this script.")
    if iterations < 1 or not 1 <= chunk <= 64 << 20:
        raise BackupError("This backup is damaged.")
    return data[: HEADER.size], iterations, salt, chunk, prefix


def decrypt(data: bytes, passphrase: str) -> bytes:
    """Mirrors BackupFormat.decrypt: chunked AES-256-GCM, index and final flag authenticated."""
    from cryptography.exceptions import InvalidTag
    from cryptography.hazmat.primitives.ciphers.aead import AESGCM

    header, iterations, salt, chunk, prefix = read_header(data)
    aes = AESGCM(derive_key(passphrase, salt, iterations))
    stored = chunk + TAG
    out = io.BytesIO()
    pos, index = HEADER.size, 0
    while True:
        block = data[pos : pos + stored]
        pos += len(block)
        final = len(block) < stored
        if len(block) < TAG:
            raise BackupError("This backup is incomplete (it was cut short).")
        nonce = prefix + struct.pack(">I", index)
        aad = header + struct.pack(">IB", index, 1 if final else 0)
        try:
            out.write(aes.decrypt(nonce, block, aad))
        except InvalidTag:
            if index == 0:
                raise BackupError("This passphrase doesn't open this backup (or the file is damaged).") from None
            raise BackupError("This backup is damaged.") from None
        if final:
            if pos != len(data):
                raise BackupError("This backup is damaged.")
            return out.getvalue()
        index += 1


def refuse_unsafe(out: Path) -> None:
    """No plain copy inside a git repo or a syncing folder."""
    p = out.resolve()
    for parent in (p, *p.parents):
        if (parent / ".git").exists():
            raise BackupError(f"{parent} is a git repository. Pick a folder outside it.")
        name = parent.name.lower()
        if any(m in name for m in SYNC_MARKERS):
            raise BackupError(f"{parent} syncs to the cloud. Pick a folder that stays on this laptop.")
    for var in ("OneDrive", "OneDriveConsumer", "OneDriveCommercial"):
        root = os.environ.get(var)
        if root:
            r = Path(root).resolve()
            if p == r or r in p.parents:
                raise BackupError(f"{p} is inside OneDrive. Pick a folder that stays on this laptop.")


def export_csv(db_path: Path, dest: Path) -> list[str]:
    tables = []
    con = sqlite3.connect(f"file:{db_path}?mode=ro", uri=True)
    try:
        for (name,) in con.execute("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' ORDER BY name"):
            cur = con.execute(f'SELECT * FROM "{name}"')
            cols = [d[0] for d in cur.description]
            with open(dest / f"{db_path.stem}.{name}.csv", "w", newline="", encoding="utf-8") as f:
                w = csv.writer(f)
                w.writerow(cols)
                w.writerows(cur)
            tables.append(name)
    finally:
        con.close()
    return tables


def open_backup(src: Path, out: Path, passphrase: str) -> dict:
    refuse_unsafe(out)
    plain = decrypt(src.read_bytes(), passphrase)
    out.mkdir(parents=True, exist_ok=True)
    summary = {"databases": {}}
    with zipfile.ZipFile(io.BytesIO(plain)) as z:
        for info in z.infolist():
            name = Path(info.filename).name
            if not name or name.startswith(".") or info.is_dir():
                continue
            (out / name).write_bytes(z.read(info))
    for db in sorted(out.glob("*.db")):
        con = sqlite3.connect(f"file:{db}?mode=ro", uri=True)
        ok = con.execute("PRAGMA integrity_check").fetchone()[0]
        con.close()
        if ok != "ok":
            raise BackupError(f"{db.name} failed its integrity check.")
        summary["databases"][db.name] = export_csv(db, out)
    # Reading a WAL-mode file leaves empty -wal/-shm companions behind; they hold nothing.
    for extra in (*out.glob("*.db-shm"), *out.glob("*.db-wal")):
        if extra.stat().st_size == 0 or extra.suffix == ".db-shm":
            extra.unlink(missing_ok=True)
    manifest = out / "manifest.json"
    if manifest.exists():
        summary["manifest"] = json.loads(manifest.read_text(encoding="utf-8"))
    return summary


def main(argv=None) -> int:
    ap = argparse.ArgumentParser(description="Open an Orbit .orbitbak backup into a plain folder.")
    ap.add_argument("backup", type=Path)
    ap.add_argument("out", type=Path, help="folder to write (outside git and cloud-synced folders)")
    args = ap.parse_args(argv)
    try:
        import cryptography  # noqa: F401
    except ImportError:
        print("Needs one package: pip install cryptography", file=sys.stderr)
        return 2
    passphrase = os.environ.get("ORBIT_BACKUP_PASSPHRASE") or getpass.getpass("Passphrase: ")
    try:
        s = open_backup(args.backup, args.out, passphrase)
    except BackupError as e:
        print(e, file=sys.stderr)
        return 1
    for db, tables in s["databases"].items():
        print(f"{db}: {len(tables)} tables")
    print(f"Written to {args.out.resolve()}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
