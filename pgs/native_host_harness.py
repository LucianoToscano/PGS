"""Compile and execute reviewed standalone C++ fixtures on a Linux host.

No Android SDK/NDK, ADB, game files, shared Android runtime, or signing secrets.
The allowlist is deliberate: an arbitrary *_test.cpp may require an Android
library or a device. Those fixtures retain the separate native_harness.py path.
"""
import argparse
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile

NATIVE = Path(__file__).resolve().parent / 'native'
HOST_TESTS = (
    'auto_raid_policy', 'auto_rocket_policy', 'batch_evolution_policy',
    'buddy_emotion_policy', 'gym_repeat', 'incense_guard_policy', 'dailies_policy',
    'pvp_rank', 'remote_gym_policy', 'research_policy', 'route_gift_policy',
    'runtime_diag', 'shiny_scan_policy', 'smart_encounter_validation',
    'auto_throw_controller', 'map_auto_throw_controller',
    'auto_max_policy', 'stamp_rally_policy', 'egg_preview_model',
    'quest_preview_policy', 'quest_card', 'trainer_privacy_policy', 'pokemon_dump',
    'nearby_policy', 'pgs_scene_cache', 'pgs_scene_cache_impl', 'pgs_nearby_snapshot',
)


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('tests', nargs='*', help='Reviewed test stems; default: all')
    parser.add_argument('--list', action='store_true', help='List reviewed host fixtures')
    parser.add_argument('--download-deps', action='store_true', help='Allow the existing pinned, checksum-verified Dobby source download')
    args = parser.parse_args(argv)
    names = args.tests or list(HOST_TESTS)
    if any(name not in HOST_TESTS for name in names):
        parser.error('Only reviewed standalone fixtures may run on the host')
    if args.list:
        print('\n'.join(names))
        return 0
    if not sys.platform.startswith('linux'):
        parser.error('Linux host required; use the Android harness for device tests')
    compiler = shutil.which(os.environ.get('CXX', 'g++'))
    if compiler is None:
        parser.error('C++17 host compiler unavailable')
    failed = []
    # Check the production leaf sources against the actual renamed native headers.
    # This is syntax/type checking, not a linked Android runtime or device test.
    for source in ('auto_max.cpp', 'stamp_rally.cpp', 'egg_preview.cpp', 'quest_preview.cpp',
                       'quest_card.cpp', 'trainer_privacy.cpp', 'pgs_scene_cache.cpp',
                       'pgs_nearby_snapshot.cpp'):
        try:
            flags=[]
            if source in ('egg_preview.cpp', 'quest_card.cpp'):
                from native_build import ensure_dobby
                dependency=ensure_dobby(NATIVE.parent, download=args.download_deps)
                flags=['-I'+str(dependency/'include')]
            subprocess.run([compiler, '-std=c++17', '-fsyntax-only', *flags, str(NATIVE / source)],
                           check=True, timeout=90)
        except (OSError, RuntimeError, subprocess.SubprocessError) as exc:
            failed.append(source)
            print('FAIL ' + source + ': ' + str(exc), file=sys.stderr, flush=True)
    with tempfile.TemporaryDirectory(prefix='pgs-native-host-') as work:
        for name in names:
            source = NATIVE / (name + '_test.cpp')
            executable = Path(work) / name
            print('=== ' + name + ' ===', flush=True)
            try:
                subprocess.run([compiler, '-std=c++17', '-O2', '-pthread',
                                str(source), '-o', str(executable)],
                               check=True, timeout=90)
                # Assertions remain enabled (no NDEBUG). Never pass a device or .so.
                subprocess.run([str(executable)], check=True, timeout=60)
            except (OSError, subprocess.SubprocessError) as exc:
                failed.append(name)
                print('FAIL ' + name + ': ' + str(exc), file=sys.stderr, flush=True)
    fixture_failures = sum(name in names for name in failed)
    print(f'Host fixtures: {len(names) - fixture_failures}/{len(names)} passed')
    if failed:
        print('Failed: ' + ', '.join(failed), file=sys.stderr)
    return int(bool(failed))


if __name__ == '__main__':
    raise SystemExit(main())
