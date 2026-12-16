"""Password-authenticated OpenSSH sessions for the two application hosts.

The master prompts on the controlling terminal. Workers use only that connection,
so their input and output remain available for data, including gzip streams.
"""
import argparse
from contextlib import contextmanager, ExitStack
import os
from pathlib import Path
import shlex
import stat
import subprocess
import tempfile
import time


HOSTS = {1: 'root@8.211.120.109', 2: 'root@13.42.147.134'}
_OPTIONS = (
    '-F', '/dev/null', '-T', '-o', 'StrictHostKeyChecking=yes',
    '-o', 'UpdateHostKeys=no', '-o', 'ConnectTimeout=10',
    '-o', 'ServerAliveInterval=15', '-o', 'ServerAliveCountMax=2',
    '-o', 'ForwardAgent=no', '-o', 'IdentityAgent=none',
    '-o', 'PubkeyAuthentication=no', '-o', 'KbdInteractiveAuthentication=no',
)
# The multiplexing protocol routes by socket path, even if the caller supplies
# another destination. Check the actual application node before dispatch.
_PROBE = 'python3 -I -B -c ' + shlex.quote(
    'import json,os; print(os.geteuid(),'
    'json.load(open("/var/lib/application-cluster/entry-formal.json"))["nodeId"])'
)


class SessionError(RuntimeError):
    pass


def add_socket_arguments(parser):
    for node in HOSTS:
        parser.add_argument(f'--server{node}-control-socket', type=Path,
                            help=f'Use an existing trusted root connection for server {node}')


def _validate_socket(path):
    if not path.is_absolute() or '%' in str(path) or '..' in path.parts:
        raise SessionError('Use an absolute control socket path without expansions')
    try:
        directory, sock = path.parent.lstat(), path.lstat()
    except OSError as exc:
        raise SessionError('SSH control socket is missing or inaccessible') from exc
    if not (stat.S_ISDIR(directory.st_mode) and directory.st_uid == os.getuid()
            and stat.S_IMODE(directory.st_mode) == 0o700
            and stat.S_ISSOCK(sock.st_mode) and sock.st_uid == os.getuid()):
        raise SessionError('Use a user-owned SSH socket inside a private directory (0700)')
    return sock.st_dev, sock.st_ino


class Session:
    def __init__(self, node, path):
        self.node = node
        self.path = path
        self._identity = _validate_socket(path)
        check = self.argv()
        check[-1:-1] = ['-O', 'check']
        try:
            subprocess.run(check, stdin=subprocess.DEVNULL, capture_output=True,
                           timeout=10, check=True)
            probe = subprocess.run(self.argv() + [_PROBE], stdin=subprocess.DEVNULL,
                                   capture_output=True, timeout=25, check=True)
        except (subprocess.SubprocessError, OSError) as exc:
            raise SessionError(f'Server {node} SSH connection failed verification') from exc
        if probe.stdout.strip() != f'0 {node}'.encode():
            raise SessionError(f'Server {node} root identity or node ID mismatch')

    def argv(self):
        if _validate_socket(self.path) != self._identity:
            raise SessionError(f'Server {self.node} SSH socket was replaced')
        # OpenSSH normally falls back to another TCP login if a master vanishes.
        # Refuse that fallback even if the machine has other credentials.
        return ['ssh', *_OPTIONS, '-S', str(self.path), '-o', 'ControlMaster=no',
                '-o', 'BatchMode=yes', '-o', 'PasswordAuthentication=no',
                '-o', 'ProxyCommand=false', HOSTS[self.node]]


@contextmanager
def _master(node, path):
    try:
        terminal = open('/dev/tty', 'r+b', buffering=0)
    except OSError as exc:
        raise SessionError(f'Server {node} needs a terminal for SSH password entry '
                           f'or --server{node}-control-socket') from exc
    with terminal:
        args = ['ssh', *_OPTIONS, '-M', '-S', str(path), '-o', 'ControlPersist=no',
                '-o', 'PreferredAuthentications=password', '-o', 'PasswordAuthentication=yes',
                '-o', 'BatchMode=no', '-o', 'NumberOfPasswordPrompts=1',
                HOSTS[node], 'cat >/dev/null']
        # A dedicated pipe keeps the master alive. Even if this process dies,
        # closing its write end lets the remote cat and the master exit.
        proc = subprocess.Popen(args, stdin=subprocess.PIPE, stdout=subprocess.DEVNULL,
                                stderr=terminal, env={**os.environ, 'SSH_ASKPASS_REQUIRE': 'never'})
        try:
            deadline = time.monotonic() + 120
            while not path.is_socket():
                if proc.poll() is not None or time.monotonic() >= deadline:
                    raise SessionError(f'Server {node} login failed or timed out. '
                                       'Check the host fingerprint and root credentials.')
                time.sleep(0.1)
            yield
        finally:
            proc.stdin.close()
            try:
                proc.wait(timeout=3)
            except subprocess.TimeoutExpired:
                proc.terminate()
                try:
                    proc.wait(timeout=2)
                except subprocess.TimeoutExpired:
                    proc.kill()
                    proc.wait()


@contextmanager
def connect(args, nodes=(1, 2)):
    """Open only requested hosts. Caller-provided masters belong to the caller."""
    with ExitStack() as stack:
        sessions = {}
        for node in nodes:
            path = getattr(args, f'server{node}_control_socket', None)
            if path is None:
                # Short paths fit the macOS Unix-domain socket length limit.
                directory = stack.enter_context(tempfile.TemporaryDirectory(prefix='ops-', dir='/tmp'))
                path = Path(directory) / f'node-{node}'
                stack.enter_context(_master(node, path))
            sessions[node] = Session(node, Path(path))
        yield sessions


def main():
    parser = argparse.ArgumentParser(description='Check SSH login and node ID only.')
    parser.add_argument('--check', action='store_true', help='Run read-only SSH probes')
    parser.add_argument('--node', type=int, choices=tuple(HOSTS))
    add_socket_arguments(parser)
    args = parser.parse_args()
    if not args.check:
        parser.print_help()
        return
    with connect(args, [args.node] if args.node else HOSTS) as sessions:
        for node in sessions:
            print(f'Server {node} verified as root (UID 0), node ID {node}')


if __name__ == '__main__':
    main()
