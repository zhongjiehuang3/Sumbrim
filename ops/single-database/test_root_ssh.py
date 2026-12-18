"""Local tests for SSH lifetimes, data flow and backup/recovery integrity."""

import argparse
import hashlib
import json
from pathlib import Path
import shutil
import socket
import subprocess
import sys
import tempfile
import unittest
from unittest import mock

import root_ssh

HERE = Path(__file__).resolve().parent


class Connections(unittest.TestCase):
    def setUp(self):
        root = tempfile.TemporaryDirectory(dir='/tmp')
        self.addCleanup(root.cleanup)
        self.directory = Path(root.name)
        self.paths = {n: self.directory / str(n) for n in (1, 2)}
        self.args = argparse.Namespace(
            server1_control_socket=self.paths[1], server2_control_socket=self.paths[2]
        )
        for p in self.paths.values():
            self.bind(p)
        self.run = self.enter_patch(mock.patch.object(root_ssh.subprocess, 'run'))
        self.run.side_effect = lambda argv, **kw: subprocess.CompletedProcess(
            argv, 0, f"0 {argv[argv.index('-S') + 1][-1]}\n".encode()
        )

    def enter_patch(self, patch):
        self.addCleanup(patch.stop)
        return patch.start()

    def bind(self, path):
        sock = socket.socket(socket.AF_UNIX)
        self.addCleanup(sock.close)
        sock.bind(str(path))

    def test_borrowed_connections_use_one_correct_socket_each(self):
        with mock.patch.object(root_ssh, '_master') as opener:
            with root_ssh.connect(self.args) as sessions:
                for n, session in sessions.items():
                    argv = session.argv()
                    self.assertEqual(argv[-1], root_ssh.HOSTS[n])
                    self.assertEqual(argv[argv.index('-S') + 1], str(self.paths[n]))
                    for flag in (
                        'ProxyCommand=false',
                        'BatchMode=yes',
                        'StrictHostKeyChecking=yes',
                        'PubkeyAuthentication=no',
                        'PasswordAuthentication=no',
                        '-T',
                    ):
                        self.assertIn(flag, argv)
                    self.assertNotIn('-i', argv)
            opener.assert_not_called()
        self.assertEqual(len(self.run.call_args_list), 4)
        self.assertTrue(all(p.is_socket() for p in self.paths.values()))

    def test_crossed_or_nonroot_connections_stop_before_work(self):
        self.args.server1_control_socket = self.paths[2]
        with self.assertRaisesRegex(root_ssh.SessionError, 'mismatch'):
            with root_ssh.connect(self.args):
                self.fail('crossed socket reached caller')
        self.run.side_effect = None
        self.run.return_value.stdout = b'1000 1\n'
        with self.assertRaisesRegex(root_ssh.SessionError, 'mismatch'):
            with root_ssh.connect(self.args):
                self.fail('non-root session reached caller')

    def test_unavailable_master_fails_without_fallback(self):
        self.run.side_effect = subprocess.CalledProcessError(255, ['ssh'])
        with self.assertRaises(root_ssh.SessionError), root_ssh.connect(self.args):
            self.fail('disconnected socket reached caller')
        self.assertEqual(self.run.call_count, 1)

    def test_replaced_socket_is_rejected(self):
        with root_ssh.connect(self.args) as sessions:
            self.paths[1].unlink()
            self.bind(self.paths[1])
            with self.assertRaisesRegex(root_ssh.SessionError, 'replaced'):
                sessions[1].argv()

    def test_insecure_paths_rejected_before_probes(self):
        self.directory.chmod(0o755)
        with self.assertRaises(root_ssh.SessionError), root_ssh.connect(self.args):
            self.fail('public directory accepted')
        self.directory.chmod(0o700)
        self.paths[1].unlink()
        self.paths[1].symlink_to(self.paths[2])
        with self.assertRaises(root_ssh.SessionError), root_ssh.connect(self.args):
            self.fail('linked socket accepted')
        self.run.assert_not_called()

    def test_no_terminal_means_no_password_login(self):
        with (
            mock.patch('builtins.open', side_effect=OSError),
            mock.patch.object(root_ssh.subprocess, 'Popen') as launch,
        ):
            with self.assertRaisesRegex(root_ssh.SessionError, 'terminal'):
                with root_ssh.connect(argparse.Namespace()):
                    self.fail('missing TTY accepted')
            launch.assert_not_called()

    def test_interactive_login_is_separate_from_work_and_closed_on_error(self):
        events = []

        def start(cmd, **kw):
            self.assertIn('PreferredAuthentications=password', cmd)
            self.assertIn('NumberOfPasswordPrompts=1', cmd)
            self.assertIn('StrictHostKeyChecking=yes', cmd)
            self.assertEqual(kw['stdin'], subprocess.PIPE)
            self.assertEqual(kw['env']['SSH_ASKPASS_REQUIRE'], 'never')
            path = Path(cmd[cmd.index('-S') + 1])
            self.bind(path)
            proc = mock.Mock()
            proc.stdin.close.side_effect = lambda: events.append('closed')
            return proc

        paths = []
        with (
            mock.patch('builtins.open', mock.mock_open()),
            mock.patch.object(root_ssh.subprocess, 'Popen', side_effect=start) as launch,
        ):
            with self.assertRaisesRegex(RuntimeError, 'interrupted'):
                with root_ssh.connect(argparse.Namespace()) as sessions:
                    paths = [s.path for s in sessions.values()]
                    for _ in range(3):
                        for s in sessions.values():
                            s.argv()
                    raise RuntimeError('interrupted')
            self.assertEqual(launch.call_count, 2)
        self.assertEqual(events, ['closed', 'closed'])
        self.assertTrue(all(not path.parent.exists() for path in paths))


class ToolHashes(unittest.TestCase):
    def test_backup_review_and_offline_verification(self):
        cmd = [sys.executable, '-B', str(HERE / 'single_database_backup.py'), '--check-tools']
        output = subprocess.run(cmd, capture_output=True, check=True)
        self.assertEqual(
            json.loads(output.stdout),
            {'mode': 'TOOLS_VERIFIED', 'networkCalls': 0, 'filesChanged': False, 'controlSockets': [1, 2]},
        )
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            for name in (
                'single_database_backup.py',
                'capture_config.py',
                'remote_backup.py',
                'schema_fingerprint.py',
                'archive_verify.py',
                'recovery_envelope.cjs',
                'root_ssh.py',
            ):
                shutil.copyfile(HERE / name, root / name)
            cmd[2] = str(root / 'single_database_backup.py')
            for name in ('capture_config.py', 'root_ssh.py'):
                (root / name).write_text('changed')
                refused = subprocess.run(cmd, capture_output=True, text=True)
                self.assertNotEqual(refused.returncode, 0)
                self.assertIn('missing or changed: ' + name, refused.stderr)
                shutil.copyfile(HERE / name, root / name)

    def test_restore_pins_transport_and_rejects_modified_code(self):
        manifest = (HERE / 'restore-package.json').read_bytes()
        digest = hashlib.sha256(manifest).hexdigest()
        files = json.loads(manifest)['files']
        self.assertIn('root_ssh.py', files)
        self.assertIn(digest, (HERE / 'README.md').read_text())
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / 'restore-package.json').write_bytes(manifest)
            for name, expected in files.items():
                raw = (HERE / name).read_bytes()
                self.assertEqual(hashlib.sha256(raw).hexdigest(), expected)
                (root / name).write_bytes(raw)
            cmd = [
                sys.executable,
                '-B',
                str(root / 'single_database_restore.py'),
                '--execute',
                '--expected-package-sha256',
                digest,
            ]
            # No operational inputs. Stop at the next local guard on an intact package.
            good = subprocess.run(cmd, capture_output=True)
            self.assertIn(b'EXPLICIT_BINDINGS_REQUIRED', good.stderr)
            (root / 'root_ssh.py').write_text('raise AssertionError("do not import")')
            refused = subprocess.run(cmd, capture_output=True)
            self.assertNotEqual(refused.returncode, 0)
            self.assertIn(b'PACKAGE_SOURCE_CHANGED', refused.stderr)


if __name__ == '__main__':
    unittest.main()
