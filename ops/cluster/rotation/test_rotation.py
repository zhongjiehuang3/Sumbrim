import datetime
import fcntl
import os
from pathlib import Path
import tempfile
import threading
import time
import unittest
from unittest.mock import patch

import rotate_audit as audit


class Rotation(unittest.TestCase):
    def setUp(self):
        work = tempfile.TemporaryDirectory()
        self.addCleanup(work.cleanup)
        self.root = Path(work.name)
        self.path = self.root / audit.NAME
        self.path.write_bytes(b"first\n")
        self.path.chmod(0o600)
        self.day = datetime.date(2026, 1, 3)
        self.history = self.root / "audit-history"
        self.saved = self.history / "2026-01-03.jsonl"

    def test_swap_preserves_draining_worker_and_is_idempotent(self):
        with self.path.open("ab") as old:
            self.assertTrue(audit.rotate(self.root, self.day))
            self.assertTrue(audit.has_file(os.getpid(), self.saved))
            old.write(b"late\n")
        self.path.write_bytes(b"next\n")
        self.assertFalse(audit.rotate(self.root, self.day))
        self.assertEqual(self.saved.read_bytes(), b"first\nlate\n")
        self.assertEqual(self.path.read_bytes(), b"next\n")
        audit.check(self.path)
        audit.check(self.saved)

    def test_check_in_progress_delays_switch(self):
        lock = os.open(self.root, os.O_DIRECTORY)
        done = threading.Event()
        def swap():
            audit.rotate(self.root, self.day)
            done.set()
        try:
            fcntl.flock(lock, fcntl.LOCK_SH)
            t = threading.Thread(target=swap)
            t.start()
            self.assertFalse(done.wait(.12))
            self.assertEqual(self.path.read_bytes(), b"first\n")
        finally:
            os.close(lock)
        t.join(3)
        self.assertTrue(done.is_set())

    def test_bad_permissions_links_and_failed_swap(self):
        self.path.chmod(0o644)
        with self.assertRaises(RuntimeError):
            audit.rotate(self.root, self.day)
        self.path.chmod(0o600)
        other = self.root / "linked"
        os.link(self.path, other)
        with self.assertRaises(RuntimeError):
            audit.rotate(self.root, self.day)
        other.unlink()
        with patch.object(audit, "exchange", side_effect=OSError):
            with self.assertRaises(OSError):
                audit.rotate(self.root, self.day)
        self.assertEqual(self.path.read_bytes(), b"first\n")
        self.assertFalse(self.saved.exists())
        self.history.rmdir()
        self.history.symlink_to(self.root)
        with self.assertRaises(RuntimeError):
            audit.rotate(self.root, self.day)

    def test_expiry_is_private_and_age_bounded(self):
        audit.rotate(self.root, self.day)
        other = self.history / "notes"
        other.touch()
        later = self.day + datetime.timedelta(days=90)
        audit.expire(self.history, later)
        self.assertTrue(self.saved.exists())
        old = time.time() - 91 * 86400
        os.utime(self.saved, (old, old))
        audit.expire(self.history, later)
        self.assertFalse(self.saved.exists())
        self.assertTrue(other.exists())

    def test_retry_adopts_new_file_once(self):
        with patch.object(audit, "writer", return_value=34), \
                patch.object(audit, "has_file", side_effect=[False, True, True, True, True]), \
                patch.object(audit, "systemctl") as control:
            audit.reopen(34, self.path)
            audit.reopen(34, self.path)
            control.assert_called_once_with("reload", "nginx.service")
