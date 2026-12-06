"""Read-only, offline QA for explicitly authorized PGS assets and metadata.

Never fetches data, extracts APKs, modifies preferences or publishes releases.
Hash and structural checks are not visual, license or device certification.
"""
import argparse
import datetime as dt
import hashlib
import json
import math
from pathlib import Path, PurePosixPath
import re
import struct
import zipfile
import zlib

MAX_JSON = 8 * 1024 * 1024
MAX_ASSET = 64 * 1024 * 1024
MAX_ROWS = 20000
HEX = re.compile(r'[0-9a-f]{64}')


def require(ok, message):
    if not ok:
        raise ValueError(message)


def pairs_unique(pairs):
    out = {}
    for key, value in pairs:
        require(key not in out, 'Duplicate JSON key')
        out[key] = value
    return out


def reject_constant(value):
    raise ValueError('Non-finite JSON number')


def finite_float(value):
    number = float(value)
    require(math.isfinite(number), 'Non-finite JSON number')
    return number


def strict_json(raw, limit=MAX_JSON):
    require(len(raw) <= limit, 'JSON exceeds size limit')
    return json.loads(raw, object_pairs_hook=pairs_unique, parse_constant=reject_constant, parse_float=finite_float)


def bounded(path, limit):
    require(path.is_file() and not path.is_symlink(), 'Expected regular file')
    with path.open('rb') as stream:
        raw = stream.read(limit + 1)
    require(len(raw) <= limit, 'File exceeds size limit')
    return raw


def safe_path(root, name):
    require(isinstance(name, str) and name and '\\' not in name and ':' not in name,
            'Invalid relative path')
    parts = PurePosixPath(name).parts
    require(not name.startswith('/') and all(p not in ('.', '..') for p in name.split('/'))
            and all(p for p in name.split('/')), 'Invalid relative path')
    root = Path(root).resolve()
    path = root
    for part in parts:
        path = path / part
        require(not path.is_symlink(), 'Symlink not allowed')
    require(path.resolve().is_relative_to(root), 'Path escapes root')
    return path


def text(value):
    return isinstance(value, str) and 0 < len(value.strip()) <= 2048


def sha_matches(raw, expected):
    require(isinstance(expected, str) and HEX.fullmatch(expected), 'Invalid SHA-256 pin')
    require(hashlib.sha256(raw).hexdigest() == expected, 'SHA-256 mismatch')


def png_size(raw):
    require(raw.startswith(b'\x89PNG\r\n\x1a\n'), 'Invalid PNG signature')
    pos, size, idat, ended = 8, None, False, False
    while pos < len(raw):
        require(pos + 12 <= len(raw), 'Truncated PNG chunk')
        length, kind = struct.unpack_from('>I4s', raw, pos)
        end = pos + 12 + length
        require(end <= len(raw), 'Truncated PNG payload')
        data = raw[pos + 8:end - 4]
        require(zlib.crc32(kind + data) == struct.unpack_from('>I', raw, end - 4)[0], 'PNG CRC mismatch')
        if size is None:
            require(kind == b'IHDR' and length == 13, 'Missing PNG IHDR')
            w, h, depth, color, comp, filt, inter = struct.unpack('>IIBBBBB', data)
            depths = {0: (1, 2, 4, 8, 16), 2: (8, 16), 3: (1, 2, 4, 8), 4: (8, 16), 6: (8, 16)}
            require(0 < w <= 8192 and 0 < h <= 8192 and depth in depths.get(color, ())
                    and comp == filt == 0 and inter in (0, 1), 'Invalid PNG dimensions or format')
            size = (w, h)
        elif kind == b'IHDR':
            raise ValueError('Duplicate PNG IHDR')
        if kind == b'IDAT' and length:
            idat = True
        if kind == b'IEND':
            require(length == 0 and idat and end == len(raw), 'Invalid PNG end')
            ended = True
            break
        pos = end
    require(ended, 'Missing PNG IEND')
    return size


def webp_structure(raw):
    require(len(raw) >= 12 and raw[:4] == b'RIFF' and raw[8:12] == b'WEBP'
            and int.from_bytes(raw[4:8], 'little') + 8 == len(raw), 'Invalid WebP container')
    pos, image = 12, False
    while pos < len(raw):
        require(pos + 8 <= len(raw), 'Truncated WebP chunk header')
        kind = raw[pos:pos + 4]
        length = int.from_bytes(raw[pos + 4:pos + 8], 'little')
        end = pos + 8 + length
        require(end + (length & 1) <= len(raw), 'Truncated WebP chunk payload')
        if length & 1:
            require(raw[end] == 0, 'Invalid WebP padding')
        if kind in (b'VP8 ', b'VP8L', b'ANMF'):
            require(length >= {b'VP8 ': 10, b'VP8L': 5, b'ANMF': 16}[kind], 'Truncated WebP image header')
            image = True
        pos = end + (length & 1)
    require(image, 'Missing WebP image chunk')


def asset_audit(root, entries):
    require(isinstance(entries, list) and 0 < len(entries) <= MAX_ROWS, 'Invalid asset manifest')
    seen = set()
    for row in entries:
        require(isinstance(row, dict), 'Invalid asset record')
        path = safe_path(root, row.get('path'))
        key = path.relative_to(Path(root).resolve()).as_posix().casefold()
        require(key not in seen, 'Duplicate asset path')
        seen.add(key)
        raw = bounded(path, MAX_ASSET)
        sha_matches(raw, row.get('sha256'))
        if path.suffix.lower() == '.png':
            dims = (row.get('width'), row.get('height'))
            require(all(type(n) is int for n in dims) and png_size(raw) == dims, 'PNG dimension mismatch')
        elif path.suffix.lower() == '.webp':
            webp_structure(raw)
        else:
            raise ValueError('Unsupported asset format')
    return {'assets_checked': len(seen), 'scope': 'structural_and_hash_only'}


def provenance(row):
    require(isinstance(row, dict) and all(text(row.get(k)) for k in ('source', 'version', 'license')),
            'Missing explicit dataset provenance')


def iso_date(value):
    require(isinstance(value, str) and re.fullmatch(r'\d{4}-\d{2}-\d{2}', value), 'Invalid date')
    return dt.date.fromisoformat(value)


def research_state(row, as_of):
    start = iso_date(row['valid_from']) if row.get('valid_from') is not None else None
    end = iso_date(row['valid_until']) if row.get('valid_until') is not None else None
    require(not (start and end and start > end), 'Reversed validity interval')
    return ('future' if start and as_of < start else 'expired' if end and as_of > end
            else 'current' if start and end else 'unknown')


def catalog(document, as_of):
    require(isinstance(document, dict) and type(document.get('schema')) is int
            and document['schema'] == 1, 'Unsupported catalog schema')
    provenance(document)
    rows = document.get('records')
    require(isinstance(rows, list) and len(rows) <= MAX_ROWS, 'Invalid catalog records')
    seen = set()
    counts = {k: 0 for k in ('species', 'move', 'item', 'research')}
    research = {'current': 0, 'expired': 0, 'future': 0, 'unknown': 0}
    for row in rows:
        require(isinstance(row, dict) and row.get('kind') in counts and text(row.get('id'))
                and text(row.get('name')), 'Invalid catalog record')
        kind = row['kind']
        key = (kind, row['id'])
        require(key not in seen, 'Duplicate catalog identity')
        seen.add(key)
        counts[kind] += 1
        if kind == 'research':
            require(text(row.get('task')) and text(row.get('reward')), 'Incomplete research record')
            research[research_state(row, as_of)] += 1
    return {'counts': counts, 'research_validity': research, 'as_of': as_of.isoformat(), 'offline': True}


def query_catalog(document, as_of, kind, query='', limit=50):
    catalog(document, as_of)
    require(kind in ('species', 'move', 'item', 'research') and isinstance(query, str)
            and len(query) <= 200 and type(limit) is int and 1 <= limit <= 100, 'Invalid query')
    result = []
    needle = query.casefold()
    for row in sorted(document['records'], key=lambda r: (r['kind'], r['id'])):
        if row['kind'] != kind or not any(needle in row.get(k, '').casefold()
                                          for k in ('id', 'name') + (('task', 'reward') if kind == 'research' else ())):
            continue
        selected = {k: row[k] for k in ('id', 'name')}
        if kind == 'research':
            selected.update(task=row['task'], reward=row['reward'], validity=research_state(row, as_of))
        result.append(selected)
    return {'kind': kind, 'matched': len(result), 'results': result[:limit], 'offline': True}


def official_brand_assets(root):
    pins = (
        ('pgs-shield.png', 1536, 1536, '2ec36185070caa74c8b950319e21d7003edebb59bc6db6509ecf59f968716066'),
        ('pgs-full.png', 4096, 4096, 'ff6b4ea72b6b519894c21804eb03e7b01a799b7fd3ce5a2c3dc6c6e5d5cbb01b'),
        ('pgs-wordmark.png', 4096, 1704, '8ad6e5d80075145154ebfc343d91469da970fa7cfa729b9f6e31479307d4b29e'),
    )
    rows = [{'path': folder + '/' + name, 'width': w, 'height': h, 'sha256': digest}
            for folder in ('website/public', 'pgs/branding') for name, w, h, digest in pins]
    rows.append({'path': 'pgs/branding/pgs-shield.webp',
                 'sha256': 'bbe9c2fbf0e864ab48f6a122358d206443a0ff7113dc7544b20c5187f0ae9e76'})
    return asset_audit(root, rows)


def dataset_audit(root, entries, as_of):
    require(isinstance(entries, list) and 0 < len(entries) <= MAX_ROWS, 'Invalid dataset manifest')
    seen = set()
    for row in entries:
        provenance(row)
        path = safe_path(root, row.get('path'))
        key = path.relative_to(Path(root).resolve()).as_posix().casefold()
        require(key not in seen, 'Duplicate dataset path')
        seen.add(key)
        raw = bounded(path, MAX_JSON)
        sha_matches(raw, row.get('sha256'))
        data = strict_json(raw)
        require(isinstance(data, (dict, list)), 'Expected dataset JSON object or array')
        if row.get('type') == 'catalog':
            catalog(data, as_of)
            require(all(row[k] == data[k] for k in ('source', 'version', 'license')),
                    'Catalog provenance mismatch')
        elif row.get('type') != 'json':
            raise ValueError('Unsupported dataset type')
    return {'datasets_checked': len(seen), 'license_claims_verified': False, 'offline': True}


def apkm_metadata(path, package, version, version_code, arches, expected_sha):
    require(isinstance(expected_sha, str) and HEX.fullmatch(expected_sha), 'Invalid archive SHA-256 pin')
    require(path.is_file() and not path.is_symlink(), 'Expected regular APKM')
    with path.open('rb') as stream:
        require(hashlib.file_digest(stream, 'sha256').hexdigest() == expected_sha, 'Archive SHA-256 mismatch')
        stream.seek(0)
        with zipfile.ZipFile(stream) as archive:
            names = archive.namelist()
            require(len(names) == len(set(names)), 'Duplicate APKM entries')
            apks = [n for n in names if n.endswith('.apk')]
            require('base.apk' in apks and 1 <= len(apks) <= 100, 'Invalid APK split set')
            meta = archive.getinfo('info.json')
            require(0 < meta.file_size <= 65536, 'APKM metadata exceeds size limit')
            with archive.open(meta) as reader:
                info = strict_json(reader.read(65537), 65536)
    require(isinstance(info, dict), 'Invalid APKM metadata object')
    code = info.get('versioncode')
    require(type(code) in (int, str) and re.fullmatch(r'[1-9]\d*', str(code)), 'Invalid APKM version code')
    actual = info.get('arches')
    require(isinstance(actual, list) and all(text(a) for a in actual) and len(set(actual)) == len(actual),
            'Invalid APKM architectures')
    require(info.get('pname') == package and info.get('release_version') == version
            and str(code) == str(version_code) and set(actual) == set(arches), 'APKM profile mismatch')
    return {'metadata_matches': True, 'splits': len(apks), 'signature_verified': False}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest='mode', required=True)
    for mode in ('assets', 'datasets', 'catalog'):
        p = sub.add_parser(mode)
        p.add_argument('manifest', type=Path)
        if mode != 'catalog':
            p.add_argument('--root', type=Path, required=True)
        if mode != 'assets':
            p.add_argument('--as-of', type=iso_date, required=True)
        if mode == 'catalog':
            p.add_argument('--kind', choices=('species', 'move', 'item', 'research'))
            p.add_argument('--query', default='')
            p.add_argument('--limit', type=int, default=50)
    p = sub.add_parser('branding')
    p.add_argument('--root', type=Path, required=True)
    p = sub.add_parser('apkm')
    p.add_argument('path', type=Path)
    p.add_argument('--package', required=True)
    p.add_argument('--version', required=True)
    p.add_argument('--version-code', required=True)
    p.add_argument('--arch', action='append', required=True)
    p.add_argument('--sha256', required=True)
    args = parser.parse_args()
    try:
        if args.mode == 'apkm':
            report = apkm_metadata(args.path, args.package, args.version, args.version_code, args.arch, args.sha256)
        elif args.mode == 'branding':
            report = official_brand_assets(args.root)
        else:
            data = strict_json(bounded(args.manifest, MAX_JSON))
            if args.mode == 'assets':
                report = asset_audit(args.root, data)
            elif args.mode == 'datasets':
                report = dataset_audit(args.root, data, args.as_of)
            else:
                report = query_catalog(data, args.as_of, args.kind, args.query, args.limit) if args.kind else catalog(data, args.as_of)
        print(json.dumps(report, sort_keys=True))
    except (OSError, ValueError, KeyError, TypeError, zipfile.BadZipFile) as error:
        parser.exit(1, 'QA rejected: ' + str(error) + '\n')


if __name__ == '__main__':
    main()
