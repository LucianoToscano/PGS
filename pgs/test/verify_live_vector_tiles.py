"""Explicit network smoke test of the shipped MVT decoder. Not part of offline unittest discovery."""
import argparse
import gzip
import hashlib
import io
from pathlib import Path
import subprocess
import tempfile
import urllib.request

ROOT = Path(__file__).resolve().parents[1]
LIMIT = 4 * 1024 * 1024
SAMPLES = {
    "sao-paulo": (14, 6068, 9297),
    "shibuya": (14, 14549, 6452),
}

class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None

def fetch(sample):
    z, x, y = sample
    url = f"https://tiles.openfreemap.org/planet/latest/{z}/{x}/{y}.pbf"
    request = urllib.request.Request(url, headers={
        "User-Agent": "PGS/0.1 (+https://github.com/LucianoToscano/PGS)",
        "Accept": "application/x-protobuf,application/vnd.mapbox-vector-tile,application/octet-stream",
        "Accept-Encoding": "gzip",
    })
    with urllib.request.build_opener(NoRedirect()).open(request, timeout=15) as response:
        if response.status != 200:
            raise RuntimeError(f"Tile HTTP {response.status}")
        mime = response.headers.get_content_type().lower()
        if not any(t in mime for t in ("protobuf", "vector-tile", "octet-stream", "pbf")):
            raise RuntimeError(f"Unexpected MIME: {mime}")
        raw = response.read(LIMIT + 1)
    if len(raw) > LIMIT:
        raise RuntimeError("Compressed tile exceeded limit")
    if raw.startswith(b"\x1f\x8b"):
        with gzip.GzipFile(fileobj=io.BytesIO(raw)) as stream:
            raw = stream.read(LIMIT + 1)
    if not raw or len(raw) > LIMIT:
        raise RuntimeError("Empty or oversized urban tile")
    return raw

def main():
    parser=argparse.ArgumentParser()
    parser.add_argument('--visual-output',type=Path)
    args=parser.parse_args()
    with tempfile.TemporaryDirectory(prefix="vector-live-") as work:
        folder = Path(work)
        fixture = folder / "LiveTile.java"
        fixture.write_text("""package dev.pgs;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
public final class LiveTile {
    public static void main(String[] args) throws Exception {
        for(String file:args){
            MapVectorData.Tile tile=MapVectorData.decode(Files.readAllBytes(Path.of(file)));
            Map<String,Integer> layers=new TreeMap<>();
            for(MapVectorData.Feature f:tile.features)layers.merge(f.layer,1,Integer::sum);
            if(tile.vertices<=0||layers.getOrDefault("transportation",0)<=0)
                throw new AssertionError("Urban tile lacks road geometry");
            System.out.println(Path.of(file).getFileName()+": vertices="+tile.vertices+" layers="+layers);
        }
    }
}
""", encoding="utf-8")
        subprocess.run(["javac", "-encoding", "UTF-8", "-d", work,
            str(ROOT / "src/dev/pgs/MapVectorData.java"), str(fixture)], check=True, timeout=30)
        paths = []
        for name, sample in SAMPLES.items():
            data = fetch(sample)
            dest = folder / (name + ".pbf")
            dest.write_bytes(data)
            print(name, "bytes=", len(data), "sha256=", hashlib.sha256(data).hexdigest(), flush=True)
            paths.append(str(dest))
        subprocess.run(["java", "-cp", work, "dev.pgs.LiveTile", *paths], check=True, timeout=30)
        if args.visual_output:
            subprocess.run(["javac","-encoding","UTF-8","-cp",work,"-d",work,
                str(ROOT/"src/dev/pgs/MapVectorStyle.java"),str(ROOT/"test/MapVectorStyleVisual.java")],check=True,timeout=30)
            subprocess.run(["java","-Djava.awt.headless=true","-cp",work,"dev.pgs.MapVectorStyleVisual",
                str(args.visual_output.resolve()),*paths],check=True,timeout=30)

if __name__ == "__main__":
    main()
