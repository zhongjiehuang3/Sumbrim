"""Offline checks for candidate location and private-directory safeguards."""
import ast
import json
import os
from pathlib import Path
import stat
import subprocess
import sys
import tempfile
import unittest

SCRIPT = Path(__file__).resolve().parent / 'single_database_backup.py'


def load_helpers():
    """Load only the audited constants and helpers, without running a backup."""
    tree = ast.parse(SCRIPT.read_text())
    wanted = []
    for node in tree.body:
        if isinstance(node, ast.Assign) and any(
                isinstance(target, ast.Name) and target.id in ('PRIVATE', 'BACKUPS')
                for target in node.targets):
            wanted.append(node)
        if isinstance(node, ast.FunctionDef) and node.name in ('need', 'privatedir'):
            wanted.append(node)
    scope = {'P': Path, 'os': os, 'stat': stat}
    exec(compile(ast.Module(body=wanted, type_ignores=[]), str(SCRIPT), 'exec'), scope)
    return scope


class CandidateSafetyTest(unittest.TestCase):
    def test_candidate_is_private_and_not_historical(self):
        scope = load_helpers()
        self.assertEqual(scope['BACKUPS'], scope['PRIVATE'] / 'Candidates')
        self.assertNotIn('Historical_Archives', str(scope['BACKUPS']))
        self.assertNotIn('onedrive', str(scope['BACKUPS']).lower())

    def test_private_directory_rejects_links_and_open_permissions(self):
        check = load_helpers()['privatedir']
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            private = root / 'private'
            private.mkdir(mode=0o700)
            check(private)
            private.chmod(0o755)
            with self.assertRaises(RuntimeError):
                check(private)
            private.chmod(0o700)
            link = root / 'link'
            link.symlink_to(private, target_is_directory=True)
            with self.assertRaises(RuntimeError):
                check(link)

    def test_default_plan_does_not_touch_servers(self):
        result = subprocess.run([sys.executable, '-B', str(SCRIPT)],
                                check=True, capture_output=True, text=True)
        plan = json.loads(result.stdout)
        self.assertEqual(plan['mode'], 'LOCAL_PLAN_ONLY')
        self.assertEqual(plan['networkCalls'], 0)
        self.assertIs(plan['filesChanged'], False)
        self.assertIn('owner-private candidate', plan['destination'])


if __name__ == '__main__':
    unittest.main()
