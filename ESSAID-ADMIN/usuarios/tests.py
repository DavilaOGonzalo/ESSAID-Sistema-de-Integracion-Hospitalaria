import os
import subprocess
import sys
import unittest
from pathlib import Path


PROJECT_ROOT = Path(__file__).resolve().parents[1]


class DjangoSettingsSecurityTests(unittest.TestCase):
    def run_settings(self, code, *, debug=None, secret_key=None):
        env = os.environ.copy()
        env.pop("DEBUG", None)
        env.pop("SECRET_KEY", None)
        if debug is not None:
            env["DEBUG"] = debug
        if secret_key is not None:
            env["SECRET_KEY"] = secret_key
        return subprocess.run(
            [sys.executable, "-c", code],
            cwd=PROJECT_ROOT,
            env=env,
            capture_output=True,
            text=True,
            check=False,
        )

    def test_debug_defaults_to_false(self):
        result = self.run_settings(
            "from ESSAID.settings import DEBUG; print(DEBUG)",
            secret_key="test-only-unique-secret-key",
        )
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(result.stdout.strip(), "False")

    def test_production_requires_explicit_secret_key(self):
        result = self.run_settings("import ESSAID.settings")
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("Set SECRET_KEY", result.stderr)

    def test_local_debug_can_start_with_ephemeral_key(self):
        result = self.run_settings(
            "from ESSAID.settings import DEBUG, SECRET_KEY; "
            "print(DEBUG, bool(SECRET_KEY), SECRET_KEY != 'local-development-only-change-before-deploy')",
            debug="true",
        )
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(result.stdout.strip(), "True True True")

    def test_known_insecure_key_is_rejected_even_in_debug(self):
        result = self.run_settings(
            "import ESSAID.settings",
            debug="true",
            secret_key="local-development-only-change-before-deploy",
        )
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("Replace the insecure development SECRET_KEY", result.stderr)
