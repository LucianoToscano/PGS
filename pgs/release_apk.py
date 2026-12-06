"""Create a signed full PGS APK from a validated ARM64 package run.
Only library-only configuration splits can be merged; resource/code splits fail closed.
"""
import argparse
import copy
import json
import os
from pathlib import Path
import re
import shutil
import struct
import zipfile
import axml
import build
import nonroot
import runtime_assets


def standalone_manifest(data):
    header, chunks, pool, _, _ = axml._parse(data)
    remove = set()
    pending = None
    for i, event, name, attrs, depth in axml._walk(chunks, pool):
        if event == 'start' and (name == 'uses-split' or (name == 'meta-data' and attrs.get((axml.ANDROID_NS, 'name')) in ('com.android.vending.splits', 'com.android.vending.splits.required'))):
            pending = (i, depth)
        if pending and event == 'end' and depth == pending[1]:
            remove.update(range(pending[0], i+1)); pending = None
    output = []
    for i, (kind, original) in enumerate(chunks):
        if i in remove: continue
        raw = bytearray(original)
        if kind == 0x102:
            h = axml._u16(raw, 2)
            name = pool.string(axml._u32(raw, h+4))
            start, size, count = struct.unpack_from('<HHH', raw, h+8)
            brand_label = name == 'application'
            if name == 'activity':
                for index in range(count):
                    at = h+start+index*size
                    if pool.string(axml._u32(raw,at+4)) == 'name' and raw[at+15] == 3:
                        brand_label = pool.string(axml._u32(raw,at+16)) == 'com.nianticproject.holoholo.libholoholo.unity.UnityMainActivity'
            kept, indexes = [], {}
            for index in range(count):
                at = h+start+index*size; attr = bytearray(raw[at:at+size])
                ns, key = pool.string(axml._u32(attr, 0)), pool.string(axml._u32(attr, 4))
                if ns == axml.ANDROID_NS and key in ('requiredSplitTypes', 'splitTypes', 'isSplitRequired'): continue
                if brand_label and ns == axml.ANDROID_NS and key == 'label':
                    label = pool.add('Pok\u00e9mon GO'); struct.pack_into('<I', attr, 8, label); struct.pack_into('<HBBI', attr, 12, 8, 0, 3, label)
                indexes[index+1] = len(kept)+1; kept.append(attr)
            prefix = raw[:h+start]
            struct.pack_into('<H', prefix, h+12, len(kept))
            for offset in (14, 16, 18):
                old = axml._u16(prefix, h+offset); struct.pack_into('<H', prefix, h+offset, indexes.get(old, 0))
            raw = prefix+b''.join(kept)+raw[h+start+size*count:]
            struct.pack_into('<I', raw, 4, len(raw))
        output.append((kind, bytes(raw)))
    output[0] = (1, pool.build())
    body = b''.join(raw for _, raw in output)
    prefix = bytearray(data[:header]); struct.pack_into('<I', prefix, 4, header+len(body))
    result = bytes(prefix)+body
    info = axml.inspect_manifest(result)
    if info['split']: raise ValueError('Standalone output still declares a split')
    return result


def merge(apks, output, *, pgs_previous_version_code=None):
    package, base, rows, abis = nonroot.inspect_set(apks)
    if package == 'dev.pgs.preview':
        raise ValueError('Controls preview cannot be packaged as a PGS release')
    if package != 'com.nianticlabs.pokemongo' or abis != {'arm64-v8a'}:
        raise ValueError('Release supports the ARM64 Pokemon GO APK set only')
    extras = []
    for path, info in rows:
        if path == base: continue
        if info['split'] != 'config.arm64_v8a': raise ValueError('Unsupported split: '+str(info['split']))
        with zipfile.ZipFile(path) as archive:
            for entry in archive.infolist():
                if entry.is_dir() or entry.filename == 'AndroidManifest.xml' or nonroot.signature_entry(entry.filename): continue
                if not re.fullmatch(r'lib/arm64-v8a/[A-Za-z0-9_.+-]+\.so', entry.filename):
                    raise ValueError('Cannot merge resource/code split entry: '+entry.filename)
                extras.append((path, entry))
    with zipfile.ZipFile(base) as source, zipfile.ZipFile(output, 'w') as target:
        seen = set()
        for entry in source.infolist():
            if nonroot.signature_entry(entry.filename): continue
            seen.add(entry.filename)
            if entry.filename == 'AndroidManifest.xml':
                manifest = standalone_manifest(source.read(entry))
                if pgs_previous_version_code is not None:
                    from pgs_update import next_version_code, patch_manifest_version_code
                    current_code = axml.inspect_manifest(manifest)['versionCode']
                    replacement = next_version_code(current_code, pgs_previous_version_code)
                    manifest = patch_manifest_version_code(manifest, current_code, replacement)
                target.writestr(copy.copy(entry), manifest); continue
            with source.open(entry) as reader, target.open(copy.copy(entry), 'w') as writer: shutil.copyfileobj(reader, writer)
        for path, entry in extras:
            if entry.filename in seen: raise ValueError('Duplicate split member: '+entry.filename)
            seen.add(entry.filename)
            with zipfile.ZipFile(path) as archive, archive.open(entry) as reader, target.open(copy.copy(entry), 'w') as writer: shutil.copyfileobj(reader, writer)
        if 'lib/arm64-v8a/libil2cpp.so' not in seen: raise ValueError('Game runtime missing')


def release_identity(ledger, candidate_floor=None):
    """PGS releases require the existing keystore and keep the PGS filename."""
    ledger = Path(ledger)
    if not ledger.is_file():
        raise RuntimeError('PGS version ledger is missing; refusing legacy upstream APK naming')
    if not os.environ.get('PGS_KEYSTORE'):
        raise RuntimeError('Existing PGS release keystore is required; development signing is forbidden')
    from pgs_update import MAX_VERSION_CODE
    previous_code = int(ledger.read_text(encoding='utf-8').strip())
    if not 1 <= previous_code < MAX_VERSION_CODE:
        raise ValueError('Invalid recorded PGS versionCode')
    if candidate_floor is not None:
        if type(candidate_floor) is not int or not previous_code <= candidate_floor < MAX_VERSION_CODE:
            raise ValueError('Candidate version floor cannot decrease the published ledger')
        previous_code = candidate_floor
    return 'PGS.apk', previous_code


def verify_pgs_release_signer(apk, is_pgs):
    """Fail closed if a complete PGS build has another signing certificate."""
    if not is_pgs:
        return
    from pgs_update import PGS_SIGNER, cert_digests
    if cert_digests(apk) != [PGS_SIGNER]:
        Path(apk).unlink(missing_ok=True)
        raise RuntimeError('Signed PGS APK certificate mismatch; release blocked')


def assert_apk_not_debuggable(apk):
    """Fail closed if the APK about to be signed is debuggable.

    This checks the merged artefact itself, not the input manifest:
    merge()/standalone_manifest() rewrite the manifest, so only a check
    after merge() covers what apksigner is about to sign. The predicate
    mirrors the existing input check in release(): anything that is not
    None/False counts as debuggable.
    """
    apk = Path(apk)
    with zipfile.ZipFile(apk) as archive:
        try:
            data = archive.read('AndroidManifest.xml')
        except KeyError:
            raise ValueError('APK has no AndroidManifest.xml; refusing to sign ' + str(apk)) from None
    if axml.inspect_manifest(data).get('debuggable') not in (None, False):
        raise ValueError('Debuggable APK cannot be packaged as a PGS release')


def release(run, destination, *, candidate_floor=None):
    run = Path(run).resolve(); destination = Path(destination).resolve()
    report = json.loads((run/'report.json').read_text(encoding='utf8'))
    if report.get('package') == 'dev.pgs.preview':
        raise ValueError('Controls preview cannot be packaged as a PGS release')
    apks = []
    for row in report['outputs']:
        path = Path(row['file']).resolve()
        if path.parent != run or runtime_assets.sha256(path) != row['sha256']: raise ValueError('Build receipt mismatch')
        apks.append(path)
    package, base, rows, _ = nonroot.inspect_set(apks)
    if package != 'com.nianticlabs.pokemongo':
        raise ValueError('Release input must be the complete game package, not a preview')
    identity = next(info for path, info in rows if path == base)
    with zipfile.ZipFile(base) as archive:
        _, chunks, pool, _, _ = axml._parse(archive.read('AndroidManifest.xml'))
        for _, event, name, attrs, depth in axml._walk(chunks, pool):
            if event == 'start' and name == 'application' and depth == 1:
                if attrs.get((axml.ANDROID_NS, 'debuggable')) not in (None, False):
                    raise ValueError('Debuggable APK cannot be packaged as a PGS release')
    game_version = identity.get('versionName')
    game_code = identity.get('versionCode')
    if not isinstance(game_version, str) or not game_version or not isinstance(game_code, int):
        raise ValueError('Base game must declare versionName and numeric versionCode')
    # PGS always requires its own version ledger, output filename and signing identity.
    ledger = Path(__file__).resolve().parent / 'PGS_LAST_VERSION_CODE'
    output_name, previous_pgs_version = release_identity(ledger, candidate_floor)
    signing = build.signing_args(require_configured=True)
    destination.mkdir(parents=True, exist_ok=True)
    unsigned = destination / 'unsigned.apk'
    aligned = destination / 'aligned.apk'
    signed = destination / output_name
    merge(apks, unsigned, pgs_previous_version_code=previous_pgs_version)
    # Guard the artefact that is about to be signed, not just the input:
    # merge()/standalone_manifest() rewrite the manifest.
    assert_apk_not_debuggable(unsigned)
    with zipfile.ZipFile(unsigned) as preview:
        apk_version_code = axml.inspect_manifest(preview.read('AndroidManifest.xml'))['versionCode']
    nonroot.command(build.android_tool('zipalign'), '-f', '-P', '16', '4', unsigned, aligned)
    nonroot.command(build.android_tool('apksigner'), 'sign', *signing, '--out', signed, aligned)
    nonroot.command(build.android_tool('apksigner'), 'verify', signed)
    verify_pgs_release_signer(signed, previous_pgs_version is not None)
    nonroot.command(build.android_tool('zipalign'), '-c', '-P', '16', '4', signed)
    (destination/'SHA256SUMS.txt').write_text(runtime_assets.sha256(signed)+'  '+signed.name+'\n', encoding='utf8')
    (destination/'build-info.json').write_text(json.dumps({'game_version':game_version,'game_version_code':game_code,'apk_version_code':apk_version_code,'architecture':'arm64-v8a','hook_runtime_architectures':report.get('runtime_abis',[report.get('runtime_abi','arm64-v8a')]),'input_sha256':report['input_sha256'],'apk_sha256':runtime_assets.sha256(signed),'source_commit':os.environ.get('GITHUB_SHA'),'device_tested':False},indent=2)+'\n',encoding='utf8')
    unsigned.unlink(); aligned.unlink()
    print('Release candidate:', signed)
    return signed

if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--run', type=Path, required=True)
    parser.add_argument('--output', type=Path, default=build.BUILD/'release')
    parser.add_argument('--candidate-floor', type=int, help='Verified previous signed Android code; must not decrease ledger')
    args = parser.parse_args(); release(args.run, args.output, candidate_floor=args.candidate_floor)
