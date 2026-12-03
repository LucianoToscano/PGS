"""Reject incomplete or mixed Android release bundles before upload/publication."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import zipfile

from pgs_offline_qa import bounded, strict_json, pairs_unique

DOWNLOADS = ('PGS.apk', 'PGS-Root.apk', 'PGS-Root-module.zip')
MAX_RECEIPT = 4 * 1024 * 1024
MAX_CHECKSUMS = 64 * 1024


def digest(path):
    with path.open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()


def json_object(raw):
    obj = strict_json(raw, MAX_RECEIPT)
    if not isinstance(obj, dict):
        raise ValueError('Invalid metadata object')
    return obj


def checked(archive):
    names = archive.namelist()
    if len(names) != len(set(names)):
        raise ValueError('Duplicate ZIP entry')


def small_entry(archive, name):
    info = archive.getinfo(name)
    if not 0 < info.file_size <= MAX_RECEIPT:
        raise ValueError('Metadata too large or empty: ' + name)
    with archive.open(info) as stream:
        raw = stream.read(MAX_RECEIPT + 1)
    if len(raw) > MAX_RECEIPT:
        raise ValueError('Metadata too large: ' + name)
    return raw


def verify(folder, tag):
    folder = Path(folder)
    if not isinstance(tag, str) or not re.fullmatch(r'v[0-9]+\.[0-9]+\.[0-9]+', tag):
        raise ValueError('Invalid release tag')
    for name in (*DOWNLOADS, 'build-info.json', 'root-build-info.json', 'SHA256SUMS.txt'):
        if (folder / name).is_symlink() or not (folder / name).is_file() or not (folder / name).stat().st_size:
            raise ValueError('Missing or empty release file: ' + name)
    checksums = {}
    for line in bounded(folder / 'SHA256SUMS.txt', MAX_CHECKSUMS).decode('utf-8').splitlines():
        checksum, name = line.split('  ', 1)
        if not re.fullmatch(r'[0-9a-f]{64}', checksum) or name not in DOWNLOADS:
            raise ValueError('Invalid release checksum record')
        if name in checksums:
            raise ValueError('Duplicate checksum: ' + name)
        checksums[name] = checksum
    actual = {name: digest(folder / name) for name in DOWNLOADS}
    if checksums != actual:
        raise ValueError('Release checksums do not match the three downloads')
    normal = json_object(bounded(folder / 'build-info.json', MAX_RECEIPT))
    root = json_object(bounded(folder / 'root-build-info.json', MAX_RECEIPT))
    if (normal['apk_sha256'] != actual[DOWNLOADS[0]] or
            root['installer_sha256'] != actual[DOWNLOADS[1]] or
            root['module_sha256'] != actual[DOWNLOADS[2]]):
        raise ValueError('Build receipts do not match the downloads')
    if (not isinstance(root.get('target'), dict) or not isinstance(normal.get('game_version'), str)
            or not normal['game_version'].strip() or type(normal.get('game_version_code')) is not int
            or normal['game_version_code'] <= 0 or type(root['target'].get('versionCode')) is not int):
        raise ValueError('Invalid game target receipt')
    if (normal['game_version'] != root['target']['versionName'] or
            normal['game_version_code'] != root['target']['versionCode']):
        raise ValueError('Rooted and non-rooted game targets differ')
    if root['version'] != tag:
        raise ValueError('Rooted build version differs from release tag')
    with zipfile.ZipFile(folder / DOWNLOADS[0]) as apk:
        checked(apk)
        mode = json_object(small_entry(apk, 'assets/pgs/mode.json'))
        if mode.get('pgsVersion') != tag:
            raise ValueError('Non-rooted build version differs from release tag')
    with zipfile.ZipFile(folder / DOWNLOADS[2]) as module:
        checked(module)
        props = pairs_unique(line.split('=', 1) for line in small_entry(module, 'module.prop').decode().splitlines()
                            if '=' in line)
        if props.get('id') != 'pgs' or props.get('version') != tag:
            raise ValueError('Module identity/version differs from release tag')
    with zipfile.ZipFile(folder / DOWNLOADS[1]) as installer:
        checked(installer)
        embedded = [name for name in installer.namelist() if name.startswith('assets/') and name.endswith('.zip')]
        if len(embedded) != 1:
            raise ValueError('Installer must contain exactly one module ZIP')
        if installer.getinfo(embedded[0]).file_size != (folder / DOWNLOADS[2]).stat().st_size:
            raise ValueError('Installer embeds a different module from the published ZIP')
        with installer.open(embedded[0]) as stream:
            if hashlib.file_digest(stream, 'sha256').hexdigest() != actual[DOWNLOADS[2]]:
                raise ValueError('Installer embeds a different module from the published ZIP')
    return actual


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('folder', type=Path)
    parser.add_argument('--tag', required=True)
    args = parser.parse_args()
    try:
        report = verify(args.folder, args.tag)
    except (OSError, ValueError, KeyError, TypeError, zipfile.BadZipFile) as error:
        parser.exit(1, 'Rejected: ' + str(error) + '\n')
    for name, checksum in report.items():
        print(checksum + '  ' + name)
