"""Verify the preview artifact, not runtime alignment or a game APK."""
from pathlib import Path
import sys
import zipfile

root = Path(__file__).resolve().parent
manifest = (root / "src/main/AndroidManifest.xml").read_text(encoding="utf-8")
assert 'dev.pgs.VectorControlsPreviewActivity' in manifest
assert 'ACCESS_FINE_LOCATION' not in manifest and 'ACCESS_COARSE_LOCATION' not in manifest
assert 'usesCleartextTraffic="false"' in manifest
apk = Path(sys.argv[1])
with zipfile.ZipFile(apk) as z:
    names = z.namelist()
    assert len(names) == len(set(names)), "duplicate archive entries"
    assert {"AndroidManifest.xml","assets/light.json","assets/dark.json",
            "assets/pgs/map-icons/stop.png","assets/pgs/map-icons/gym.png",
            "assets/pgs/map-icons/pokemon-names.json","assets/pgs/feed-icons/pokemon/25.png"} <= set(names)
    assert any(n.startswith("lib/arm64-v8a/") and n.endswith(".so") for n in names)
    assert not any(n.startswith("lib/") and not n.startswith("lib/arm64-v8a/") for n in names)
    print("Integrated preview APK bytes:", apk.stat().st_size)
    print("Native compressed bytes:", sum(i.compress_size for i in z.infolist() if i.filename.startswith("lib/")))
    print("Existing map/feed assets compressed bytes:", sum(i.compress_size for i in z.infolist() if i.filename.startswith(("assets/pgs/map-icons/","assets/pgs/feed-icons/"))))
print("Integrated preview package checks passed; device tests remain required.")
