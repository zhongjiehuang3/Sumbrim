"""Rotate a private Nginx audit stream without changing its access requirements."""

import ctypes
import datetime
import fcntl
import os
from pathlib import Path
import re
import stat
import subprocess
import time

PRIVATE = Path("/var/lib/nginx/entry/private")
NAME = "durability-audit.jsonl"
KEEP_DAYS = 90


def require(ok, reason):
    if not ok:
        raise RuntimeError(reason)


def check(path, directory=False):
    s = path.lstat()
    kind = stat.S_ISDIR(s.st_mode) if directory else stat.S_ISREG(s.st_mode) and s.st_nlink == 1
    mode = 0o700 if directory else 0o600
    require(kind and s.st_uid == os.geteuid() and stat.S_IMODE(s.st_mode) == mode,
            "Unsafe private audit path")
    return s


def exchange(a, b):
    # Both names exist throughout. Old workers can keep appending to the archive.
    fn = ctypes.CDLL(None, use_errno=True).renameat2
    fn.argtypes = [ctypes.c_int, ctypes.c_char_p, ctypes.c_int, ctypes.c_char_p, ctypes.c_uint]
    if fn(-100, os.fsencode(a), -100, os.fsencode(b), 2):  # AT_FDCWD, RENAME_EXCHANGE
        raise OSError(ctypes.get_errno(), "Cannot exchange audit files")


def rotate(directory, day):
    """Serialize only the file change with the admission checker's shared lock."""
    check(directory, directory=True)
    live = directory / NAME
    history = directory / "audit-history"
    history.mkdir(mode=0o700, exist_ok=True)
    check(history, directory=True)
    target = history / (day.isoformat() + ".jsonl")
    root = os.open(directory, os.O_DIRECTORY | os.O_NOFOLLOW)
    try:
        fcntl.flock(root, fcntl.LOCK_EX)
        before = check(live)
        if target.exists() or target.is_symlink():
            check(target)
            return False
        if not before.st_size:
            return False
        with live.open("rb") as src:
            os.fsync(src.fileno())
        new = os.open(target, os.O_WRONLY | os.O_CREAT | os.O_EXCL | os.O_NOFOLLOW, 0o600)
        try:
            os.fsync(new)
            check(target)
            try:
                exchange(live, target)
            except OSError:
                # Only discard our own unused empty file after a failed syscall.
                if os.path.samestat(target.lstat(), os.fstat(new)) and target.stat().st_size == 0:
                    target.unlink()
                raise
            require(os.path.samestat(check(live), os.fstat(new)) and
                    os.path.samestat(check(target), before), "Unexpected audit inode")
        finally:
            os.close(new)
        hist = os.open(history, os.O_DIRECTORY | os.O_NOFOLLOW)
        try:
            os.fsync(hist)
            os.fsync(root)
        finally:
            os.close(hist)
        return True
    finally:
        os.close(root)


def systemctl(*args):
    return subprocess.check_output(["/usr/bin/systemctl", *args], text=True, timeout=18).strip()


def writer():
    pid = int(systemctl("show", "nginx.service", "-p", "MainPID", "--value"))
    require(pid > 1 and systemctl("is-active", "nginx.service") == "active", "Inactive Nginx")
    return pid


def has_file(pid, path):
    info = check(path)
    for fd in Path("/proc", str(pid), "fd").iterdir():
        try:
            if os.path.samestat(fd.stat(), info):
                return True
        except FileNotFoundError:
            continue
    return False


def reopen(pid, live):
    # A retry must also finish an interrupted handoff, even after the daily swap.
    if not has_file(pid, live):
        systemctl("reload", "nginx.service")
        for _ in range(100):
            if has_file(pid, live):
                break
            time.sleep(0.1)
    require(writer() == pid and has_file(pid, live), "Nginx did not adopt the current audit file")


def expire(history, day):
    check(history, directory=True)
    for p in history.iterdir():
        if not re.fullmatch(r"\d{4}-\d{2}-\d{2}\.jsonl", p.name):
            continue
        if (day - datetime.date.fromisoformat(p.stem)).days >= KEEP_DAYS:
            info = check(p)
            # A delayed writer may have appended after the original handoff.
            if time.time() - info.st_mtime >= KEEP_DAYS * 86400:
                p.unlink()


def main():
    require(os.geteuid() == 0, "Run under the rotation service")
    os.umask(0o077)
    day = datetime.datetime.now(datetime.timezone.utc).date()
    pid = writer()
    live = PRIVATE / NAME
    check(PRIVATE, directory=True)
    check(live)
    reopen(pid, live)
    changed = rotate(PRIVATE, day)
    reopen(pid, live)
    expire(PRIVATE / "audit-history", day)
    print("Audit writer verified, rotated =", changed)


if __name__ == "__main__":
    main()
