"""Additional PGS release integrity tests; unsigned synthetic ZIPs only."""
import hashlib
import json
from pathlib import Path
import tempfile
import unittest
import warnings
import zipfile
import verify_release as v


class ReleaseIntegrity(unittest.TestCase):
    tag = 'v0.0.99'

    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        self.normal, self.installer, self.module = [self.root / n for n in v.DOWNLOADS]
        self.archive(self.normal, [('assets/pgs/mode.json', json.dumps({'pgsVersion': self.tag}))])
        self.archive(self.module, [('module.prop', 'id=pgs\nversion=' + self.tag)])
        self.archive(self.installer, [('assets/module.zip', self.module.read_bytes())])
        self.refresh()

    def archive(self, path, entries):
        with warnings.catch_warnings(), zipfile.ZipFile(path, 'w') as z:
            warnings.simplefilter('ignore', UserWarning)
            for name, data in entries:
                z.writestr(name, data)

    def refresh(self):
        sha = lambda p: hashlib.sha256(p.read_bytes()).hexdigest()
        (self.root / 'SHA256SUMS.txt').write_text(''.join(sha(p) + '  ' + p.name + '\n'
                                                        for p in (self.normal, self.installer, self.module)))
        (self.root / 'build-info.json').write_text(json.dumps({'apk_sha256': sha(self.normal),
            'game_version': '0.439.0', 'game_version_code': 123}))
        (self.root / 'root-build-info.json').write_text(json.dumps({'installer_sha256': sha(self.installer),
            'module_sha256': sha(self.module), 'version': self.tag,
            'target': {'versionName': '0.439.0', 'versionCode': 123}}))

    def test_valid_bundle(self):
        self.assertEqual(set(v.verify(self.root, self.tag)), set(v.DOWNLOADS))

    def test_duplicate_receipt_key(self):
        path = self.root / 'build-info.json'
        path.write_text(path.read_text().replace('{', '{"game_version":"wrong",', 1))
        with self.assertRaisesRegex(ValueError, 'Duplicate metadata key'):
            v.verify(self.root, self.tag)

    def test_duplicate_archive_entry(self):
        self.archive(self.normal, [('assets/pgs/mode.json', '{}'), ('assets/pgs/mode.json', '{}')])
        self.refresh()
        with self.assertRaisesRegex(ValueError, 'Duplicate ZIP'):
            v.verify(self.root, self.tag)

    def test_invalid_checksum_record(self):
        path = self.root / 'SHA256SUMS.txt'
        path.write_text(path.read_text() + '0' * 64 + '  ../unknown\n')
        with self.assertRaisesRegex(ValueError, 'Invalid release checksum'):
            v.verify(self.root, self.tag)

    def test_mismatched_embedded_module(self):
        self.archive(self.installer, [('assets/module.zip', b'wrong')])
        self.refresh()
        with self.assertRaisesRegex(ValueError, 'different module'):
            v.verify(self.root, self.tag)

    def test_metadata_limit(self):
        (self.root / 'build-info.json').write_bytes(b'x' * (v.MAX_RECEIPT_BYTES + 1))
        with self.assertRaisesRegex(ValueError, 'Metadata too large'):
            v.verify(self.root, self.tag)

    def test_duplicate_module_property(self):
        self.archive(self.module, [('module.prop', 'id=other\nid=pgs\nversion=' + self.tag)])
        self.archive(self.installer, [('assets/module.zip', self.module.read_bytes())])
        self.refresh()
        with self.assertRaisesRegex(ValueError, 'Duplicate metadata key'):
            v.verify(self.root, self.tag)

    def test_nonfinite_metadata(self):
        p = self.root / 'build-info.json'
        p.write_text(p.read_text().replace('{', '{"extra":1e999,', 1))
        with self.assertRaisesRegex(ValueError, 'Non-finite metadata number'):
            v.verify(self.root, self.tag)

    def test_bool_version_code(self):
        p = self.root / 'build-info.json'
        data = json.loads(p.read_text())
        data['game_version_code'] = True
        p.write_text(json.dumps(data))
        with self.assertRaisesRegex(ValueError, 'Invalid game target'):
            v.verify(self.root, self.tag)


if __name__ == '__main__':
    unittest.main()
