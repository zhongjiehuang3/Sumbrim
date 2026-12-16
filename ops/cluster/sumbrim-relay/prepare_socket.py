"""On a cold Nginx start, remove only a refused, unchanged relay socket."""
from pathlib import Path
import errno
import os
import socket
import stat


def cleanup(path):
    parent = path.parent
    if not parent.exists():
        return
    info = parent.lstat()
    if parent.resolve() != parent or info.st_uid != os.geteuid() or info.st_mode & 0o022:
        raise RuntimeError("Unexpected Sumbrim relay directory")
    try:
        original = path.lstat()
    except FileNotFoundError:
        return
    if not stat.S_ISSOCK(original.st_mode) or original.st_uid != os.geteuid() or original.st_nlink != 1:
        raise RuntimeError("Unexpected file at Sumbrim relay socket")
    with socket.socket(socket.AF_UNIX, socket.SOCK_STREAM) as probe:
        probe.settimeout(1)
        result = probe.connect_ex(str(path))
    if result == errno.ECONNREFUSED and os.path.samestat(original, path.lstat()):
        path.unlink()


if __name__ == "__main__":
    cleanup(Path("/var/lib/nginx/entry/sumbrim/relay.sock"))
