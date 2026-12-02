"""Check the isolated map build, not physical GPU or game integration."""
import json
import pathlib
import sys
import zipfile

ROOT = pathlib.Path(__file__).resolve().parent
for name in ("light", "dark"):
    style = json.loads((ROOT / "src/main/assets" / (name + ".json")).read_text(encoding="utf-8"))
    assert style["version"] == 8
    assert style["sources"]["openmaptiles"]["url"] == "https://tiles.openfreemap.org/planet"
    assert "OpenStreetMap" in style["sources"]["openmaptiles"]["attribution"]
    assert len(style["layers"]) == 19
    assert len({layer["id"] for layer in style["layers"]}) == 19
    assert all(any(layer["id"] == road + "-casing" for layer in style["layers"]) for road in ("roads-minor", "roads-secondary", "roads-main"))
    assert all(layer["type"] == "background" or layer["source"] in style["sources"] for layer in style["layers"])
manifest = (ROOT / "src/main/AndroidManifest.xml").read_text(encoding="utf-8")
assert "ACCESS_FINE_LOCATION" not in manifest
assert "ACCESS_COARSE_LOCATION" not in manifest
assert "usesCleartextTraffic=\"false\"" in manifest
if len(sys.argv) == 2:
    apk = pathlib.Path(sys.argv[1])
    with zipfile.ZipFile(apk) as z:
        names = set(z.namelist())
        assert {"assets/light.json", "assets/dark.json", "AndroidManifest.xml"} <= names
        assert any(n.startswith("lib/arm64-v8a/") and n.endswith(".so") for n in names)
        assert not any(n.startswith("lib/") and not n.startswith("lib/arm64-v8a/") for n in names)
        assert not any(n.startswith("assets/") and n.lower().endswith((".png", ".webp", ".jpg")) for n in names)
        print("APK bytes:", apk.stat().st_size)
        print("Native compressed bytes:", sum(i.compress_size for i in z.infolist() if i.filename.startswith("lib/")))
print("Preview package/style checks passed (not device rendering).")
