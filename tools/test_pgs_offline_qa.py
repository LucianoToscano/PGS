"""Device-free synthetic fixtures for offline QA; no private or game input."""
import datetime as dt
import hashlib
import json
from pathlib import Path
import struct
import tempfile
import unittest
import zipfile
import zlib

import pgs_offline_qa as qa


def png(w=1, h=1):
    def chunk(kind, data):
        return struct.pack('>I', len(data)) + kind + data + struct.pack('>I', zlib.crc32(kind + data))
    return (b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', w, h, 8, 6, 0, 0, 0))
            + chunk(b'IDAT', zlib.compress((b'\0' + b'\0' * 4 * w) * h)) + chunk(b'IEND', b''))


class OfflineQA(unittest.TestCase):
    today = dt.date(2026, 12, 3)

    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)

    def write(self, name, data):
        path = self.root / name
        path.write_bytes(data)
        return hashlib.sha256(data).hexdigest()

    def asset(self, data=None):
        return {'path': 'sprite.png', 'width': 1, 'height': 1,
                'sha256': self.write('sprite.png', png() if data is None else data)}

    def record(self, kind, ident):
        return {'kind': kind, 'id': ident, 'name': 'Synthetic'}

    def doc(self):
        return {'schema': 1, 'source': 'fixture', 'version': '1', 'license': 'synthetic',
                'records': [self.record('species', '1'), self.record('move', '1'), self.record('item', '1'),
                            {**self.record('research', '1'), 'task': 'Example task', 'reward': 'Example reward',
                             'valid_from': '2026-12-01', 'valid_until': '2026-12-03'}]}

    def test_sprite_structure(self):
        self.assertEqual(qa.asset_audit(self.root, [self.asset()])['assets_checked'], 1)
        for data in (b'broken', png()[:-1], png()[:-5] + b'xxxxx'):
            with self.subTest(data=data), self.assertRaises(ValueError):
                qa.asset_audit(self.root, [self.asset(data)])

    def test_asset_pin_dimensions_and_path(self):
        row = self.asset()
        for bad in ({**row, 'width': 2}, {**row, 'sha256': '0' * 64}, {**row, 'path': '../sprite.png'}):
            with self.subTest(bad=bad), self.assertRaises(ValueError):
                qa.asset_audit(self.root, [bad])
        with self.assertRaisesRegex(ValueError, 'Duplicate'):
            qa.asset_audit(self.root, [row, row])

    def test_webp_structure(self):
        def riff(body):
            return b'RIFF' + (len(body) + 4).to_bytes(4, 'little') + b'WEBP' + body

        def chunk(kind, data):
            return kind + len(data).to_bytes(4, 'little') + data + (b'\0' if len(data) & 1 else b'')

        lossless = chunk(b'VP8L', b'\x2f\0\0\0\0')
        for body in (lossless, chunk(b'VP8 ', b'\0' * 10), chunk(b'VP8X', b'\0' * 10) + lossless):
            with self.subTest(body=body):
                raw = riff(body)
                row = {'path': 'fixture.webp', 'sha256': self.write('fixture.webp', raw)}
                self.assertEqual(qa.asset_audit(self.root, [row])['assets_checked'], 1)
        for body in (b'', b'VP8L', b'VP8L\x20\0\0\0x', chunk(b'JUNK', b'x'),
                     chunk(b'VP8L', b''), lossless[:-1], lossless[:-1] + b'x'):
            with self.subTest(body=body), self.assertRaises(ValueError):
                raw = riff(body)
                row = {'path': 'fixture.webp', 'sha256': self.write('fixture.webp', raw)}
                qa.asset_audit(self.root, [row])

    def test_brand_pin_mismatch(self):
        row = self.asset()
        self.write('sprite.png', png(2, 1))
        with self.assertRaisesRegex(ValueError, 'SHA-256 mismatch'):
            qa.asset_audit(self.root, [row])

    def test_metadata_catalog(self):
        report = qa.catalog(self.doc(), self.today)
        self.assertEqual(report['counts'], {'species': 1, 'move': 1, 'item': 1, 'research': 1})
        self.assertTrue(report['offline'])
        self.assertNotIn('records', report)

    def test_research_validity(self):
        doc = self.doc()
        for day, state in ((dt.date(2026, 11, 30), 'future'), (self.today, 'current'),
                           (dt.date(2026, 12, 4), 'expired')):
            self.assertEqual(qa.catalog(doc, day)['research_validity'][state], 1)
        del doc['records'][-1]['valid_from']
        self.assertEqual(qa.catalog(doc, self.today)['research_validity']['unknown'], 1)

    def test_catalog_search(self):
        report = qa.query_catalog(self.doc(), self.today, 'research', 'example reward', 1)
        self.assertEqual(report['matched'], 1)
        self.assertEqual(report['results'][0]['validity'], 'current')
        self.assertEqual(qa.query_catalog(self.doc(), self.today, 'species', 'missing')['matched'], 0)
        with self.assertRaises(ValueError):
            qa.query_catalog(self.doc(), self.today, 'research', limit=101)

    def test_catalog_rejects_ambiguity(self):
        for raw in (b'{"a":1,"a":2}', b'{"a":NaN}', b'{"a":Infinity}', b'{"a":1e999}'):
            with self.assertRaises(ValueError):
                qa.strict_json(raw)
        doc = self.doc()
        doc['records'].append(doc['records'][0])
        with self.assertRaisesRegex(ValueError, 'Duplicate'):
            qa.catalog(doc, self.today)
        doc = self.doc()
        doc['records'][-1]['valid_from'] = '2026-12-04'
        with self.assertRaisesRegex(ValueError, 'Reversed'):
            qa.catalog(doc, self.today)
        with self.assertRaisesRegex(ValueError, 'size'):
            qa.strict_json(b'{}', 1)

    def test_dataset_audit(self):
        raw = json.dumps(self.doc()).encode()
        row = {'path': 'data.json', 'sha256': self.write('data.json', raw), 'source': 'fixture',
               'version': '1', 'license': 'synthetic', 'type': 'catalog'}
        result = qa.dataset_audit(self.root, [row], self.today)
        self.assertEqual(result['datasets_checked'], 1)
        self.assertFalse(result['license_claims_verified'])
        with self.assertRaises(ValueError):
            qa.dataset_audit(self.root, [{**row, 'license': ''}], self.today)
        with self.assertRaises(ValueError):
            qa.dataset_audit(self.root, [row, row], self.today)
        with self.assertRaisesRegex(ValueError, 'provenance mismatch'):
            qa.dataset_audit(self.root, [{**row, 'version': '2'}], self.today)

    def test_official_repository_brand(self):
        root = Path(__file__).resolve().parents[1]
        if not (root / 'pgs' / 'branding').is_dir():
            self.skipTest('Standalone fixture run; repository assets unavailable')
        self.assertEqual(qa.official_brand_assets(root)['assets_checked'], 7)

    def apkm(self, metadata):
        path = self.root / 'input.apkm'
        with zipfile.ZipFile(path, 'w') as archive:
            archive.writestr('base.apk', b'synthetic')
            archive.writestr('info.json', metadata)
        return path, hashlib.sha256(path.read_bytes()).hexdigest()

    def test_apkm_metadata(self):
        raw = b'{"pname":"example","release_version":"1.0","versioncode":"123","arches":["arm64-v8a"]}'
        path, digest = self.apkm(raw)
        self.assertFalse(qa.apkm_metadata(path, 'example', '1.0', 123, ['arm64-v8a'], digest)['signature_verified'])
        for invalid in (raw.replace(b'"123"', b'true'), raw.replace(b'"123"', b'123.0'),
                        raw.replace(b'"pname":"example"', b'"pname":"other","pname":"example"'),
                        b'[]', raw.replace(b'"1.0"', b'"1.1"')):
            with self.subTest(invalid=invalid), self.assertRaises(ValueError):
                path, digest = self.apkm(invalid)
                qa.apkm_metadata(path, 'example', '1.0', 123, ['arm64-v8a'], digest)


if __name__ == '__main__':
    unittest.main()
