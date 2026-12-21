"""Tests for open_backup.py against a dummy backup made by Orbit dev (invented sample data).

    python -m unittest tools/test_open_backup.py
"""
import csv
import tempfile
import unittest
from pathlib import Path

import open_backup as ob

HERE = Path(__file__).resolve().parent
SAMPLE = HERE / "testdata" / "sample.orbitbak"
PASS = "devtest123"  # The passphrase of the dummy test backup only.


class OpenBackupTest(unittest.TestCase):
    def setUp(self):
        # Outside the repo, so the git-repository guard doesn't refuse it.
        self.tmp = tempfile.TemporaryDirectory()
        self.out = Path(self.tmp.name) / "plain"

    def tearDown(self):
        self.tmp.cleanup()

    def test_opens_the_app_made_backup(self):
        s = ob.open_backup(SAMPLE, self.out, PASS)
        self.assertIn("orbit.db", s["databases"])
        self.assertIn("tasks", s["databases"]["orbit.db"])
        self.assertEqual(1, s["manifest"]["format"])
        with open(self.out / "orbit.tasks.csv", encoding="utf-8") as f:
            titles = [r["title"] for r in csv.DictReader(f)]
        self.assertIn("Read chapter 4", titles)
        settings = (self.out / "settings.json").read_text(encoding="utf-8")
        self.assertNotIn("notion_token", settings)

    def test_wrong_passphrase(self):
        with self.assertRaises(ob.BackupError):
            ob.open_backup(SAMPLE, self.out, "not the passphrase")

    def test_one_flipped_byte(self):
        data = bytearray(SAMPLE.read_bytes())
        for i in (0, 20, ob.HEADER.size + 5, len(data) // 2, len(data) - 1):
            bad = bytearray(data)
            bad[i] ^= 1
            with self.assertRaises(ob.BackupError):
                ob.decrypt(bytes(bad), PASS)

    def test_truncated(self):
        data = SAMPLE.read_bytes()
        for cut in (10, ob.HEADER.size, ob.HEADER.size + 8, len(data) - 1):
            with self.assertRaises(ob.BackupError):
                ob.decrypt(data[:cut], PASS)

    def test_extra_bytes(self):
        with self.assertRaises(ob.BackupError):
            ob.decrypt(SAMPLE.read_bytes() + b"\x00", PASS)

    def test_refuses_git_and_cloud_folders(self):
        with self.assertRaises(ob.BackupError):
            ob.refuse_unsafe(HERE / "plain-copy")  # inside this repository
        cloud = Path(self.tmp.name) / "Dropbox" / "orbit"
        with self.assertRaises(ob.BackupError):
            ob.refuse_unsafe(cloud)


if __name__ == "__main__":
    unittest.main()
