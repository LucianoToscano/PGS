"""Offline read-only ZIP/APK inventory; no extraction, network or signing claims."""
import argparse
import hashlib
import json
from pathlib import PurePosixPath
from zipfile import ZipFile

MAX_FILES = 100_000
MAX_BYTES = 8 * 1024**3

def digest(stream):
    h = hashlib.sha256()
    for chunk in iter(lambda: stream.read(1024 * 1024), b""):
        h.update(chunk)
    return h.hexdigest()

def inventory(path):
    with open(path, "rb") as source:
        apk_sha = digest(source)
        source.seek(0)
        with ZipFile(source) as archive:
            entries = archive.infolist()
            if len(entries) > MAX_FILES or sum(x.file_size for x in entries) > MAX_BYTES:
                raise ValueError("archive exceeds inventory bounds")
            files = {}
            for entry in entries:
                if entry.is_dir():
                    continue
                name = entry.filename
                if name in files or name.startswith("/") or "\\" in name or ".." in PurePosixPath(name).parts:
                    raise ValueError("duplicate or unsafe archive member")
                with archive.open(entry) as stream:
                    files[name] = {"sha256": digest(stream), "size": entry.file_size}
            if "AndroidManifest.xml" not in files:
                raise ValueError("not an APK manifest inventory")
    return {"apk_sha256": apk_sha, "files": files}

def compare(old, new):
    a, b = old["files"], new["files"]
    return {"old_sha256": old["apk_sha256"], "new_sha256": new["apk_sha256"],
            "added": sorted(b.keys() - a.keys()), "removed": sorted(a.keys() - b.keys()),
            "changed": sorted(k for k in a.keys() & b.keys() if a[k] != b[k]),
            "unchanged_count": sum(a[k] == b[k] for k in a.keys() & b.keys())}

def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("old"); p.add_argument("new")
    args = p.parse_args()
    print(json.dumps(compare(inventory(args.old), inventory(args.new)), indent=2, sort_keys=True))

if __name__ == "__main__":
    main()
