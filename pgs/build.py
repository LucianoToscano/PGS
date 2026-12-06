"""Offline build using the installed Android SDK and JDK; no Gradle download."""
from pathlib import Path
import argparse
import re
import os
import shutil
import subprocess
import zipfile
import uuid
import hashlib
import json

ROOT = Path(__file__).resolve().parent

def source_fingerprints(root):
    paths = [*sorted((root/'src').rglob('*.java')), root/'VERSION', root/'AndroidManifest.preview.xml']
    return {p.relative_to(root).as_posix(): hashlib.sha256(p.read_bytes()).hexdigest() for p in paths}

def release_version(root):
    version = os.environ.get('PGS_VERSION', (root/'VERSION').read_text(encoding='utf-8').strip())
    if not re.fullmatch(r'v?[0-9]+\.[0-9]+\.[0-9]+(?:-[A-Za-z0-9.-]+)?', version):
        raise ValueError('Invalid PGS version')
    return 'v' + version.removeprefix('v')

LAUNCHER_BRANDING_SHA256 = "bbe9c2fbf0e864ab48f6a122358d206443a0ff7113dc7544b20c5187f0ae9e76"
LAUNCHER_BRANDING_ASSET = "pgs/branding/pgs-shield.webp"


def launcher_branding_asset():
    """Use the verified original transparent shield."""
    path = ROOT / "branding" / "pgs-shield.webp"
    if path.is_symlink() or not path.is_file() or hashlib.sha256(path.read_bytes()).hexdigest() != LAUNCHER_BRANDING_SHA256:
        raise RuntimeError("Official PGS launcher WebP is missing or differs from the verified original")
    return path


def map_icon_assets():
    """Bundled POI marker PNGs plus the Pokemon name table for assets/pgs/map-icons.

    Only direct *.png children of assets/map-icons are taken (no recursion/traversal), and the
    archive name is always the bare file name so a crafted source path cannot escape the folder.
    pokemon-names.json (the raid-boss name lookup read by the Java map) is included under the same
    bare-name, no-symlink, stays-inside-the-folder checks. Both preview and nonroot packaging reuse
    this helper, so the name table reaches the APK at assets/pgs/map-icons/pokemon-names.json.
    """
    source = ROOT / 'assets/map-icons'
    icons = {}
    if source.is_dir():
        for path in sorted(source.glob('*.png')):
            if path.is_symlink() or not path.resolve().is_relative_to(source.resolve()):
                raise ValueError("Map icon escapes asset directory")
            if path.is_file():
                icons.setdefault(path.name, path)
        names = source / 'pokemon-names.json'
        if names.is_file() and not names.is_symlink() and names.resolve().is_relative_to(source.resolve()):
            icons.setdefault(names.name, names)
    return icons

def feed_icon_assets():
    """Only numeric base-species PNGs under the bundled feed sprite directory."""
    source = ROOT / 'assets/feed-icons/pokemon'
    icons = {}
    for path in sorted(source.glob('*.png')):
        if not path.stem.isascii() or not path.stem.isdecimal():
            continue
        if path.is_symlink() or not path.resolve().is_relative_to(source.resolve()):
            raise ValueError('Feed icon escapes asset directory')
        if path.is_file():
            icons[path.name] = path
    return icons

JOYSTICK_ASSET_DIGESTS = {
    'ui_pic_joystick_right_pad.png': 'c79a8d54c9d774bf5e82ea6b0bb8515c23ec4a4de0fd53d0306f7491f4a67072',
    'ui_pic_joystick_control_ball_mini.png': 'b4fd4413b49cc04597a6c64b385ad995dadacaf646cad564e8ac469eeeed4028',
    'ui_pic_joystick_arrow.png': '9f0c2c1b29cd62920f4b6ceccc92a55da59f72065ffc94f9f724b8b2afc7c3bd',
}


def joystick_assets():
    """Exact supplied sprites, shared by preview, patched APK and root payload."""
    source = ROOT / 'assets/joystick'
    assets = {}
    for name, digest in JOYSTICK_ASSET_DIGESTS.items():
        path = source / name
        if path.is_symlink() or not path.is_file() or hashlib.sha256(path.read_bytes()).hexdigest() != digest:
            raise RuntimeError('Missing or modified original joystick sprite: ' + name)
        assets['pgs/joystick/' + name] = path
    notice = source / 'NOTICE.txt'
    if notice.is_symlink() or not notice.is_file():
        raise RuntimeError('Missing joystick provenance notice')
    assets['pgs/joystick/NOTICE.txt'] = notice
    return assets

SDK = Path(os.environ.get('ANDROID_HOME', str(Path(os.environ.get('LOCALAPPDATA', str(Path.home()))) / 'Android/Sdk')))
TOOLS = SDK / 'build-tools' / os.environ.get('PGS_BUILD_TOOLS', '36.1.0')
ANDROID = SDK / 'platforms' / os.environ.get('PGS_ANDROID_PLATFORM', 'android-36.1') / 'android.jar'
BUILD = ROOT / 'build'

def android_tool(name):
    """Resolve an Android SDK build tool for the current host OS."""
    if os.name == 'nt':
        suffix = '.bat' if name in ('d8', 'apksigner') else '.exe'
    else:
        suffix = ''
    return TOOLS / (name + suffix)

def run(*args):
    subprocess.run([str(a) for a in args], cwd=ROOT, check=True)

def signing_args(*, preview=False, require_configured=False):
    """Keep the debuggable controls preview separate from release credentials.

    Ordinary local game builds may still use the development key. A release must
    opt into require_configured and pass the independent signer-certificate check.
    """
    development = BUILD / 'pgs-development.jks'
    if preview and require_configured:
        raise ValueError('A controls preview cannot be signed for release')
    if not preview and 'PGS_KEYSTORE' in os.environ:
        key = Path(os.environ['PGS_KEYSTORE'])
        if (not key.is_file() or not os.environ.get('PGS_KEY_ALIAS')
                or not os.environ.get('PGS_STORE_PASSWORD') or not os.environ.get('PGS_KEY_PASSWORD')):
            raise RuntimeError('Configured signing key, alias or password environment variables are missing')
        if os.environ.get('PGS_STORE_PASSWORD') == 'android' or os.environ.get('PGS_KEY_PASSWORD') == 'android':
            raise RuntimeError('The public development password "android" is forbidden for signing')
        if require_configured and key.resolve() == development.resolve():
            raise RuntimeError('Development signing key is forbidden for a release')
        return ['--ks', key, '--ks-pass', 'env:PGS_STORE_PASSWORD', '--key-pass',
                'env:PGS_KEY_PASSWORD', '--ks-key-alias', os.environ['PGS_KEY_ALIAS']]
    if require_configured:
        raise RuntimeError('Existing PGS release keystore is required; development signing is forbidden')

    # Development signing has no default password. The preview passwords must
    # come from the environment; refusing to guess keeps a public password
    # out of every build. Never read the release password or alias for a preview.
    store_password = os.environ.get('PGS_PREVIEW_STORE_PASSWORD')
    key_password = os.environ.get('PGS_PREVIEW_KEY_PASSWORD')
    if not store_password or not key_password:
        raise RuntimeError('PGS_PREVIEW_STORE_PASSWORD and PGS_PREVIEW_KEY_PASSWORD must be set in the environment; there is no default development password')
    if store_password == 'android' or key_password == 'android':
        raise RuntimeError('The public development password "android" is forbidden; set private preview passwords')
    key = development
    print('Local development signing only; not a release APK.', flush=True)
    if not key.exists():
        key.parent.mkdir(parents=True, exist_ok=True)
        run('keytool', '-genkeypair', '-keystore', key,
            '-storepass:env', 'PGS_PREVIEW_STORE_PASSWORD', '-keypass:env',
            'PGS_PREVIEW_KEY_PASSWORD', '-alias', 'pgs', '-keyalg', 'RSA',
            '-keysize', '2048', '-validity', '3650', '-dname', 'CN=PGS Local Development')
    return ['--ks', key, '--ks-pass', 'env:PGS_PREVIEW_STORE_PASSWORD',
            '--key-pass', 'env:PGS_PREVIEW_KEY_PASSWORD', '--ks-key-alias', 'pgs']


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--test-only', action='store_true', help='Test coordinates and native ABI validation without the Android SDK')
    args = parser.parse_args()
    for folder in ['classes','dex','tests','input']:
        (BUILD / folder).mkdir(parents=True,exist_ok=True)
    (ROOT / 'input').mkdir(exist_ok=True)
    run('javac','-encoding','UTF-8','-d',BUILD/'tests',ROOT/'src/dev/pgs/MotionEngine.java',ROOT/'test/MotionTest.java',ROOT/'src/dev/pgs/RuntimeAbi.java',ROOT/'test/RuntimeAbiTest.java',ROOT/'src/dev/pgs/MapProjection.java',ROOT/'test/MapProjectionTest.java')
    run('java','-cp',BUILD/'tests','MotionTest')
    run('javac','-encoding','UTF-8','-d',BUILD/'tests',ROOT/'src/dev/pgs/MotionEngine.java',ROOT/'test/IdleWalkTest.java')
    run('java','-cp',BUILD/'tests','IdleWalkTest')
    run('javac','-encoding','UTF-8','-d',BUILD/'tests',ROOT/'src/dev/pgs/MotionEngine.java',ROOT/'src/dev/pgs/AutoWalkPlanner.java',ROOT/'test/AutoWalkTest.java')
    run('java','-cp',BUILD/'tests','AutoWalkTest')
    run('java','-cp',BUILD/'tests','RuntimeAbiTest')
    run('java','-cp',BUILD/'tests','MapProjectionTest')
    run('javac','-encoding','UTF-8','-d',BUILD/'tests',ROOT/'src/dev/pgs/MotionEngine.java',ROOT/'src/dev/pgs/LocationState.java',ROOT/'test/LocationStateTest.java')
    run('java','-cp',BUILD/'tests','LocationStateTest')
    run('javac','-encoding','UTF-8','-d',BUILD/'tests',ROOT/'src/dev/pgs/CameraSteering.java',ROOT/'test/CameraSteeringTest.java')
    run('java','-cp',BUILD/'tests','CameraSteeringTest')
    run('javac','-encoding','UTF-8','-d',BUILD/'tests',ROOT/'src/dev/pgs/CameraSteering.java',ROOT/'src/dev/pgs/CameraHeadingState.java',ROOT/'test/CameraHeadingStateTest.java')
    run('java','-cp',BUILD/'tests','CameraHeadingStateTest')
    run('javac','-encoding','UTF-8','-d',BUILD/'tests',ROOT/'src/dev/pgs/ShundoPacing.java',ROOT/'test/ShundoPacingTest.java')
    run('java','-cp',BUILD/'tests','dev.pgs.ShundoPacingTest')
    run('javac','-encoding','UTF-8','-d',BUILD/'tests',ROOT/'src/dev/pgs/FeedSpots.java',ROOT/'test/FeedSpotsTest.java')
    run('java','-cp',BUILD/'tests','dev.pgs.FeedSpotsTest')
    run('javac','-encoding','UTF-8','-d',BUILD/'tests',ROOT/'src/dev/pgs/UpdateRules.java',ROOT/'test/UpdateRulesTest.java')
    run('java','-cp',BUILD/'tests','dev.pgs.UpdateRulesTest')
    if args.test_only: return
    version = release_version(ROOT)
    # Fresh outputs prevent a failed compiler from silently reusing old classes.
    classes=BUILD/('compile-'+uuid.uuid4().hex[:12]); classes.mkdir()
    version_source = classes/'BuildVersion.java'
    version_source.write_text('package dev.pgs; final class BuildVersion { static final String NAME = "' + version + '"; }\n', encoding='utf-8')
    run('javac','-encoding','UTF-8','-source','8','-target','8','-classpath',ANDROID,'-d',classes,version_source,*sorted((ROOT/'src').rglob('*.java')))
    for name in ['PreviewActivity','BootstrapProvider','LogActivity','LogExport','Control','Pad','MotionEngine','RuntimeAbi','MapProjection','WorldMapDialog','SavedPlaces','LocationState','CameraSteering','CameraHeadingState']:
        if not (classes/f'dev/pgs/{name}.class').is_file():
            raise RuntimeError(f'Android compilation produced no {name} class. Check SDK access and javac output above.')
    run('javac','-encoding','UTF-8','-classpath',str(ANDROID)+os.pathsep+str(classes),'-d',BUILD/'tests',ROOT/'src/dev/pgs/SavedPlaces.java',ROOT/'test/SavedPlacesValidationTest.java')
    run('java','-cp',BUILD/'tests','SavedPlacesValidationTest')
    jar = BUILD/'controls.jar'
    with zipfile.ZipFile(jar,'w',zipfile.ZIP_DEFLATED) as out:
        for path in classes.rglob('*.class'): out.write(path,path.relative_to(classes).as_posix())
    run(android_tool('d8'),'--min-api','28','--lib',ANDROID,'--output',BUILD/'dex',jar)
    unsigned=BUILD/'preview-unsigned.apk'
    run(android_tool('aapt'),'package','-f','-M',ROOT/'AndroidManifest.preview.xml','-I',ANDROID,'-F',unsigned)
    with zipfile.ZipFile(unsigned,'a',zipfile.ZIP_DEFLATED) as out:
        out.write(BUILD/'dex/classes.dex','classes.dex')
        out.write(launcher_branding_asset(), 'assets/' + LAUNCHER_BRANDING_ASSET)
        for name,path in map_icon_assets().items(): out.write(path,'assets/pgs/map-icons/'+name)
        for name,path in feed_icon_assets().items(): out.write(path,'assets/pgs/feed-icons/pokemon/'+name)
        for name,path in joystick_assets().items(): out.write(path,'assets/'+name)
    run(android_tool('zipalign'),'-f','4',unsigned,BUILD/'preview-aligned.apk')
    apk=BUILD/'pgs-preview.apk'
    run(android_tool('apksigner'),'sign',*signing_args(preview=True),'--out',apk,BUILD/'preview-aligned.apk')
    run(android_tool('apksigner'),'verify',apk)
    shutil.copyfile(BUILD/'dex/classes.dex',BUILD/'pgs.dex')
    fingerprints=source_fingerprints(ROOT)
    (BUILD/'build-state.json').write_text(json.dumps({'version':version,'sources':fingerprints,'dex_sha256':hashlib.sha256((BUILD/'pgs.dex').read_bytes()).hexdigest()},indent=2),encoding='utf-8')
    print('Built:',apk)

if __name__=='__main__': main()
