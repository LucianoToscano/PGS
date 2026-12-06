"""Guards: a release must never be debuggable and must never use the
development signing password.

Behavioural tests (no source-text assertions): they run the real
``signing_args()`` / ``release()`` entry points with real artefacts --
temporary directories, a placeholder keystore file, a real ``report.json``
and real ZIP files -- and observe what the functions do, return or
reject.

Red/green contract (see PROPOSTA.md / PATCH.md):
  * BEFORE the P0-2 patch, ``test_preview_signing_requires_configured_password``
    and ``test_preview_signing_rejects_default_android_password`` FAIL:
    the current code silently defaults the preview passwords to "android".
  * AFTER the patch, the whole file passes.
  * The ``test_release_*`` regression tests pass before and after; they
    pin guards that already exist and must not break.

Run from the repository root (no Android SDK, no device, no keytool needed
-- the placeholder keystore means keytool is never invoked):

    python -m unittest pgs.test.test_release_debuggable_guard -v
    python pgs/test/test_release_debuggable_guard.py

NOTE on placement: ``pgs/test/`` currently holds the Java tests run by
``build.py --test-only``. This file is the first Python test there; its
final home and CI wiring (``tools/check.py`` / ``build.py --test-only``)
still need the owner's decision -- see PROPOSTA.md section 6.
"""

import os
import sys
import tempfile
import unittest
import zipfile
from pathlib import Path
from unittest import mock

# The test lives in <repo>/pgs/test/; the modules under test live in <repo>/pgs/.
sys.path.insert(0, str(Path(__file__).resolve().parent.parent))

import build  # noqa: E402
import release_apk  # noqa: E402

DEV_PASSWORD = "android"  # The public development password; must never be usable.
PREVIEW_STORE_ENV = "PGS_PREVIEW_STORE_PASSWORD"
PREVIEW_KEY_ENV = "PGS_PREVIEW_KEY_PASSWORD"
RELEASE_ENVS = (
    "PGS_KEYSTORE",
    "PGS_KEY_ALIAS",
    "PGS_STORE_PASSWORD",
    "PGS_KEY_PASSWORD",
    PREVIEW_STORE_ENV,
    PREVIEW_KEY_ENV,
)


def _clean_signing_env(extra=None):
    """Environment with every signing variable removed, plus ``extra``."""
    env = {key: value for key, value in os.environ.items()
           if key not in RELEASE_ENVS}
    if extra:
        env.update(extra)
    return env


class SigningArgsTest(unittest.TestCase):
    def setUp(self):
        self._tmp = tempfile.TemporaryDirectory()
        self.build_dir = Path(self._tmp.name)
        # A placeholder file is enough: signing_args() only generates a
        # keystore when the file is missing, so keytool is never invoked.
        (self.build_dir / "pgs-development.jks").write_bytes(b"not a real keystore")
        self._build_patch = mock.patch.object(build, "BUILD", self.build_dir)
        self._build_patch.start()
        self.addCleanup(self._build_patch.stop)
        self.addCleanup(self._tmp.cleanup)

    def test_preview_signing_requires_configured_password(self):
        """No preview password configured -> fail closed, no silent default."""
        with mock.patch.dict(os.environ, _clean_signing_env(), clear=True):
            with self.assertRaises(RuntimeError):
                build.signing_args(preview=True)
        # And the failed call must not have smuggled a default into the env.
        self.assertNotIn(PREVIEW_STORE_ENV, os.environ)
        self.assertNotIn(PREVIEW_KEY_ENV, os.environ)

    def test_preview_signing_rejects_default_android_password(self):
        """The public password must be refused even when explicitly configured."""
        env = _clean_signing_env({
            PREVIEW_STORE_ENV: DEV_PASSWORD,
            PREVIEW_KEY_ENV: DEV_PASSWORD,
        })
        with mock.patch.dict(os.environ, env, clear=True):
            with self.assertRaises(RuntimeError):
                build.signing_args(preview=True)

    def test_preview_signing_accepts_explicit_non_default_password(self):
        """A caller-supplied, non-default password signs the dev keystore."""
        env = _clean_signing_env({
            PREVIEW_STORE_ENV: "test-only-preview-store-password",
            PREVIEW_KEY_ENV: "test-only-preview-key-password",
        })
        with mock.patch.dict(os.environ, env, clear=True):
            args = build.signing_args(preview=True)
            self.assertNotEqual(os.environ[PREVIEW_STORE_ENV], DEV_PASSWORD)
            self.assertNotEqual(os.environ[PREVIEW_KEY_ENV], DEV_PASSWORD)
        args = [str(a) for a in args]
        self.assertIn("--ks", args)
        self.assertEqual(args[args.index("--ks") + 1],
                         str(self.build_dir / "pgs-development.jks"))
        # Passwords travel by env reference, never as literal values.
        self.assertIn("env:" + PREVIEW_STORE_ENV, args)
        self.assertIn("env:" + PREVIEW_KEY_ENV, args)
        self.assertNotIn("test-only-preview-store-password", args)
        self.assertNotIn("test-only-preview-key-password", args)

    def test_preview_signing_requires_both_passwords(self):
        """Only one of the two preview passwords is still a misconfiguration."""
        env = _clean_signing_env({PREVIEW_STORE_ENV: "test-only-store-password"})
        with mock.patch.dict(os.environ, env, clear=True):
            with self.assertRaises(RuntimeError):
                build.signing_args(preview=True)

    def test_release_signing_requires_configured_keystore(self):
        """Regression: require_configured=True without PGS_KEYSTORE fails."""
        with mock.patch.dict(os.environ, _clean_signing_env(), clear=True):
            with self.assertRaises(RuntimeError):
                build.signing_args(require_configured=True)

    def test_release_signing_rejects_development_keystore(self):
        """Regression: the dev keystore is forbidden for a release."""
        env = _clean_signing_env({
            "PGS_KEYSTORE": str(self.build_dir / "pgs-development.jks"),
            "PGS_KEY_ALIAS": "pgs",
            "PGS_STORE_PASSWORD": "test-only-store-password",
            "PGS_KEY_PASSWORD": "test-only-key-password",
        })
        with mock.patch.dict(os.environ, env, clear=True):
            with self.assertRaises(RuntimeError):
                build.signing_args(require_configured=True)

    def test_preview_cannot_be_signed_for_release(self):
        """Regression: preview + require_configured is contradictory."""
        env = _clean_signing_env({
            PREVIEW_STORE_ENV: "test-only-preview-store-password",
            PREVIEW_KEY_ENV: "test-only-preview-key-password",
        })
        with mock.patch.dict(os.environ, env, clear=True):
            with self.assertRaises(ValueError):
                build.signing_args(preview=True, require_configured=True)


class DebuggableGuardTest(unittest.TestCase):
    """The new release guard, exercised on real APK (ZIP) files.

    The binary AndroidManifest.xml parser (``axml.inspect_manifest``) is
    stubbed only to supply the parsed manifest -- the code under test
    still opens a real ZIP, reads the real ``AndroidManifest.xml`` entry
    and applies the release decision to it. The stub returns exactly the
    dict shape the parser returns for a debuggable / non-debuggable app.
    """

    def setUp(self):
        self._tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self._tmp.cleanup)
        self.apk = Path(self._tmp.name) / "candidate.apk"
        with zipfile.ZipFile(self.apk, "w") as archive:
            archive.writestr("AndroidManifest.xml", b"\x03\x00\x08\x00")

    def _check(self, manifest_info):
        with mock.patch.object(
                release_apk.axml, "inspect_manifest",
                return_value=manifest_info):
            return release_apk.assert_apk_not_debuggable(self.apk)

    def test_debuggable_apk_is_rejected(self):
        with self.assertRaises(ValueError):
            self._check({"package": "com.nianticlabs.pokemongo",
                         "debuggable": True})

    def test_debuggable_string_value_is_rejected(self):
        # Mirrors the existing release() predicate: anything that is not
        # None/False counts as debuggable.
        with self.assertRaises(ValueError):
            self._check({"package": "com.nianticlabs.pokemongo",
                         "debuggable": "true"})

    def test_non_debuggable_apk_passes(self):
        self._check({"package": "com.nianticlabs.pokemongo",
                     "debuggable": False})

    def test_manifest_without_debuggable_flag_passes(self):
        self._check({"package": "com.nianticlabs.pokemongo"})

    def test_apk_without_manifest_is_rejected(self):
        empty = Path(self._tmp.name) / "empty.apk"
        with zipfile.ZipFile(empty, "w") as archive:
            archive.writestr("classes.dex", b"dex\n")
        with self.assertRaises(ValueError):
            release_apk.assert_apk_not_debuggable(empty)


class ReleaseRejectsPreviewTest(unittest.TestCase):
    """Regression: the existing preview-package guards in release()."""

    def test_release_rejects_preview_report(self):
        run_dir = Path(tempfile.mkdtemp())
        self.addCleanup(lambda: __import__("shutil").rmtree(run_dir, ignore_errors=True))
        (run_dir / "report.json").write_text(
            '{"package": "dev.pgs.preview", "outputs": []}', encoding="utf-8")
        with self.assertRaises(ValueError):
            release_apk.release(run_dir, run_dir / "out")


if __name__ == "__main__":
    unittest.main()
