"""Offline tests for replacing the sole dated database snapshot."""

import contextlib
import importlib.util
import io
import json
from pathlib import Path
import sys
import tempfile
import unittest
from unittest import mock
import uuid

MODULE = Path(__file__).with_name('publish_flat_database_snapshot.py')
spec = importlib.util.spec_from_file_location('flat_publisher', MODULE)
p = importlib.util.module_from_spec(spec)
spec.loader.exec_module(p)


class PublicationTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        base = Path(self.temp.name)
        p.ROOT = base / 'cloud'
        p.WORK = base / 'private'
        p.CANDIDATES = p.WORK / 'Single_Database_Backup' / 'Candidates'
        p.STAGES = p.WORK / 'Flat_Database_Snapshots'
        p.JOURNAL = p.WORK / 'Flat_Database_Publications'
        p.ROOT.mkdir(mode=0o700)
        p.WORK.mkdir(mode=0o700)
        (p.WORK / 'Single_Database_Backup').mkdir(mode=0o700)
        p.CANDIDATES.mkdir(mode=0o700)
        p.STAGES.mkdir(mode=0o700)
        self.run = str(uuid.uuid4())
        self.restore = str(uuid.uuid4())
        self.stage = p.STAGES / ('flat-' + self.run)
        self.stage.mkdir(mode=0o700)
        self.candidate = p.CANDIDATES / ('backup-' + self.run)
        self.candidate.mkdir(mode=0o700)
        source = self.candidate / 'MANIFEST.json'
        source.write_text('{"verified":true}')
        for name in (
            'All_Databases.sql.gz.GCM',
            'Database_Accounts_and_Grants.json.GCM',
            'Server_1_Configuration.tar.gz.GCM',
            'Server_2_Configuration.tar.gz.GCM',
        ):
            (self.candidate / name).write_bytes(('candidate-' + name).encode())
        parts = []
        for name in ('All_Databases.sql.gz.GCM', 'Database_Accounts_and_Grants.json.GCM'):
            path = self.stage / name
            path.write_bytes(('encrypted-' + name).encode())
            parts.append(
                {
                    'name': name,
                    'encryptedBytes': path.stat().st_size,
                    'encryptedSha256': p.digest(path),
                    'bothRecoveryKeysAuthenticated': True,
                }
            )
        (self.stage / 'DATABASE_SUMMARY.md').write_text('summary')
        manifest = {
            'flatDatabaseOnly': True,
            'sourceServer': 2,
            'runId': self.run,
            'gtidStableDuringQuiescentBackup': True,
            'files': parts,
            'sourceBackupManifestSha256': p.digest(source),
            'sourceContentSha256': 'a' * 64,
            'createdAtUtc': '2026-11-14T22:00:00+00:00',
        }
        (self.stage / 'MANIFEST.json').write_text(json.dumps(manifest))
        self.hash = p.digest(self.stage / 'MANIFEST.json')
        proof = {
            'status': 'PASS',
            'runId': self.restore,
            'sourceManifestSha256': self.hash,
            'dataSha256': 'a' * 64,
            'isolatedMysqlExited': True,
            'ownedCleanupPerformed': True,
            'productionDatadirIdentityUnchanged': True,
        }
        canonical = p.WORK / 'Single_Database_Restore' / ('restore-' + self.restore)
        canonical.mkdir(parents=True)
        (canonical / 'completion.json').write_text(json.dumps(proof))
        (self.stage / p.RECEIPT).write_text(json.dumps(proof))
        self.old = p.ROOT / 'Databases_Backup_2026-11-13'
        self.old.mkdir()
        for name in p.FILES:
            (self.old / name).write_bytes(('old-' + name).encode())

    def tearDown(self):
        self.temp.cleanup()

    def call(self, execute=False, allow_no_restore=False):
        argv = ['publish', '--snapshot', str(self.stage), '--manifest-sha256', self.hash]
        if execute:
            argv.append('--execute')
        if allow_no_restore:
            argv.append('--allow-no-restore')
        with mock.patch.object(sys, 'argv', argv), contextlib.redirect_stdout(io.StringIO()) as output:
            p.main()
        return json.loads(output.getvalue())

    def assert_old_intact(self):
        self.assertEqual(set(p.FILES), {x.name for x in self.old.iterdir()})
        self.assertEqual(b'old-MANIFEST.json', (self.old / 'MANIFEST.json').read_bytes())

    def test_plan_then_publish_replaces_old_and_removes_candidates(self):
        plan = self.call()
        self.assertEqual('PLAN_ONLY', plan['status'])
        self.assert_old_intact()
        self.assertTrue(self.candidate.exists())
        result = self.call(execute=True)
        self.assertEqual('COMPLETE', result['status'])
        self.assertTrue(result['restoreTested'])
        current = Path(result['target'])
        self.assertEqual('Databases_Backup_2026-11-14', current.name)
        self.assertEqual(set(p.FILES) | {p.RECEIPT}, {x.name for x in current.iterdir()})
        self.assertFalse(self.old.exists())
        self.assertFalse(self.candidate.exists())
        self.assertFalse(self.stage.exists())
        self.assertFalse((p.JOURNAL / 'exclusive.lock').exists())
        self.assertEqual([current], list(p.ROOT.iterdir()))

    def test_no_restore_requires_explicit_opt_in(self):
        (self.stage / p.RECEIPT).unlink()
        with self.assertRaises(ValueError):
            self.call(execute=True)
        self.assert_old_intact()
        self.assertFalse(p.JOURNAL.exists())
        result = self.call(execute=True, allow_no_restore=True)
        self.assertFalse(result['restoreTested'])
        self.assertEqual(set(p.FILES), {x.name for x in Path(result['target']).iterdir()})
        self.assertFalse(self.candidate.exists())
        self.assertFalse(self.stage.exists())

    def test_tampered_ciphertext_refused_without_moving_old(self):
        (self.stage / 'All_Databases.sql.gz.GCM').write_bytes(b'tampered')
        with self.assertRaises(ValueError):
            self.call(execute=True)
        self.assert_old_intact()
        self.assertTrue(self.candidate.exists())
        self.assertFalse(p.JOURNAL.exists())

    def test_tampered_candidate_manifest_refused_without_moving_old(self):
        (self.candidate / 'MANIFEST.json').write_text('tampered')
        with self.assertRaises(ValueError):
            self.call(execute=True)
        self.assert_old_intact()
        self.assertFalse(p.JOURNAL.exists())

    def test_rename_failure_restores_old_folder_and_retains_evidence(self):
        real_rename = p.os.rename

        def interrupted(src, dst):
            if Path(src).name.startswith('.Databases_Backup_staging_'):
                raise OSError('simulated final rename failure')
            return real_rename(src, dst)

        with mock.patch.object(p.os, 'rename', side_effect=interrupted):
            with self.assertRaises(OSError):
                self.call(execute=True)
        self.assert_old_intact()
        self.assertTrue(self.candidate.exists())
        self.assertTrue(self.stage.exists())
        self.assertTrue((p.JOURNAL / 'exclusive.lock').is_dir())
        self.assertEqual([], list(p.ROOT.glob('.Databases_Backup_previous_*')))
        self.assertEqual(1, len(list(p.ROOT.glob('.Databases_Backup_staging_*'))))

    def test_rename_failure_restores_same_dated_existing_folder(self):
        dated = p.ROOT / 'Databases_Backup_2026-11-14'
        self.old.rename(dated)
        self.old = dated
        real_rename = p.os.rename

        def interrupted(src, dst):
            if Path(src).name.startswith('.Databases_Backup_staging_'):
                raise OSError('simulated final rename failure')
            return real_rename(src, dst)

        with mock.patch.object(p.os, 'rename', side_effect=interrupted):
            with self.assertRaises(OSError):
                self.call(execute=True)
        self.assert_old_intact()
        self.assertTrue(self.candidate.exists())
        self.assertEqual([], list(p.ROOT.glob('.Databases_Backup_previous_*')))

    def test_unrecognized_old_file_refuses_to_delete_it(self):
        unexpected = self.old / 'personal-file.txt'
        unexpected.write_text('must keep')
        with self.assertRaises(ValueError):
            self.call(execute=True)
        self.assertEqual('must keep', unexpected.read_text())
        self.assertEqual(b'old-MANIFEST.json', (self.old / 'MANIFEST.json').read_bytes())
        self.assertTrue(self.candidate.exists())
        self.assertTrue(self.stage.exists())

    def test_unrecognized_candidate_file_refused(self):
        (self.candidate / 'unexpected').write_bytes(b'keep')
        with self.assertRaises(ValueError):
            self.call(execute=True)
        self.assert_old_intact()
        self.assertFalse(p.JOURNAL.exists())


if __name__ == '__main__':
    unittest.main()
