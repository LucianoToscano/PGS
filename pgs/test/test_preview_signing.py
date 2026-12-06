"""Signing and preview boundaries; no real keys or SDK commands."""
import os
from pathlib import Path
import sys
import tempfile
import unittest
from unittest.mock import patch
import json
import xml.etree.ElementTree as ET

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import build
import release_apk


class PreviewSigningTests(unittest.TestCase):
    def setUp(self):
        work = tempfile.TemporaryDirectory()
        self.addCleanup(work.cleanup)
        self.folder = Path(work.name)
        self.enterContext(patch.object(build, 'BUILD', self.folder))
        self.enterContext(patch.dict(os.environ, {}, clear=True))
        self.run = self.enterContext(patch.object(build, 'run'))

    def test_missing_preview_passwords_fail_closed(self):
        with self.assertRaisesRegex(RuntimeError, 'must be set in the environment'):
            build.signing_args()
        with self.assertRaisesRegex(RuntimeError, 'must be set in the environment'):
            build.signing_args(preview=True)
        os.environ.update(PGS_PREVIEW_STORE_PASSWORD='android',
                          PGS_PREVIEW_KEY_PASSWORD='android')
        with self.assertRaisesRegex(RuntimeError, 'forbidden'):
            build.signing_args()
        self.run.assert_not_called()

    def test_env_passwords_create_only_local_development_key(self):
        os.environ.update(PGS_PREVIEW_STORE_PASSWORD='test-preview-store',
                          PGS_PREVIEW_KEY_PASSWORD='test-preview-key')
        args = build.signing_args()
        self.assertEqual(args[1], self.folder / 'pgs-development.jks')
        self.assertIn('env:PGS_PREVIEW_STORE_PASSWORD', args)
        self.assertEqual(os.environ['PGS_PREVIEW_STORE_PASSWORD'], 'test-preview-store')
        self.assertNotIn('PGS_STORE_PASSWORD', os.environ)
        self.run.assert_called_once()
        self.assertNotIn('android', self.run.call_args.args)
        self.assertIn('-storepass:env', self.run.call_args.args)

    def test_configured_signer_uses_only_environment_references(self):
        key = self.folder / 'release.jks'
        key.touch()
        os.environ.update(PGS_KEYSTORE=str(key), PGS_KEY_ALIAS='release',
                          PGS_STORE_PASSWORD='dummy-store', PGS_KEY_PASSWORD='dummy-key')
        args = build.signing_args(require_configured=True)
        self.assertEqual(args[1], key)
        self.assertIn('env:PGS_STORE_PASSWORD', args)
        self.assertIn('release', args)
        self.assertNotIn('dummy-store', args)
        self.assertNotIn('dummy-key', args)
        self.run.assert_not_called()

    def test_preview_ignores_explicit_release_credentials(self):
        key = self.folder / 'release.jks'
        key.touch()
        os.environ.update(PGS_KEYSTORE=str(key), PGS_KEY_ALIAS='release',
                          PGS_STORE_PASSWORD='dummy-store', PGS_KEY_PASSWORD='dummy-key')
        os.environ.update(PGS_PREVIEW_STORE_PASSWORD='test-preview-store',
                          PGS_PREVIEW_KEY_PASSWORD='test-preview-key')
        args = build.signing_args(preview=True)
        self.assertEqual(args[1], self.folder / 'pgs-development.jks')
        self.assertNotIn('release', args)
        self.assertIn('env:PGS_PREVIEW_STORE_PASSWORD', args)
        self.assertEqual(os.environ['PGS_STORE_PASSWORD'], 'dummy-store')

    def test_release_never_creates_development_key(self):
        with self.assertRaisesRegex(RuntimeError, 'development signing is forbidden'):
            build.signing_args(require_configured=True)
        self.run.assert_not_called()
        key = self.folder / 'pgs-development.jks'
        key.touch()
        os.environ.update(PGS_KEYSTORE=str(key), PGS_KEY_ALIAS='pgs',
                          PGS_STORE_PASSWORD='dummy', PGS_KEY_PASSWORD='dummy')
        with self.assertRaisesRegex(RuntimeError, 'Development signing key'):
            build.signing_args(require_configured=True)
        self.run.assert_not_called()

    def test_incomplete_explicit_configuration_fails_closed(self):
        key = self.folder / 'release.jks'
        key.touch()
        os.environ['PGS_KEYSTORE'] = str(key)
        with self.assertRaisesRegex(RuntimeError, 'Configured signing key'):
            build.signing_args()
        self.run.assert_not_called()

    def test_existing_development_key_is_not_recreated(self):
        (self.folder / 'pgs-development.jks').touch()
        os.environ.update(PGS_PREVIEW_STORE_PASSWORD='test-preview-store',
                          PGS_PREVIEW_KEY_PASSWORD='test-preview-key')
        build.signing_args(preview=True)
        self.run.assert_not_called()

    def test_preview_report_rejected_before_packaging_or_signing(self):
        (self.folder / 'report.json').write_text(json.dumps(
            {'package': 'dev.pgs.preview', 'outputs': []}), encoding='utf-8')
        destination = self.folder / 'release'
        with self.assertRaisesRegex(ValueError, 'Controls preview'):
            release_apk.release(self.folder, destination)
        self.assertFalse(destination.exists())
        self.run.assert_not_called()

    def test_preview_manifest_has_distinct_package_and_label(self):
        manifest = ET.parse(build.ROOT / 'AndroidManifest.preview.xml').getroot()
        ns = '{http://schemas.android.com/apk/res/android}'
        self.assertEqual(manifest.get('package'), 'dev.pgs.preview')
        self.assertEqual(manifest.find('application').get(ns + 'debuggable'), 'true')
        self.assertEqual(manifest.find('application').get(ns + 'label'), 'PGS Preview (test-only)')


if __name__ == '__main__':
    unittest.main()
