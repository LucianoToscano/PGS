"""Publish only the owner's explicitly authorized updater-test candidate."""
import hashlib
import json
import os
from pathlib import Path
import subprocess
import tempfile
import time

from pgs_candidate_draft import retained_asset_identity, SIGNER
from pgs_release_notes import render

REPO = "LucianoToscano/PGS"
SOURCE = "20828be28ed8b6b2854f67742aaa559001f0823c"
RUN = 46454169215
CI = 46454169132
TAG = "v0.0.7"
CODE = 2026111611
APK = "PGS.v0.0.7.apk"
ROOT = Path(__file__).resolve().parents[1]
OLD = {
    "build-info.json": (813143413, 460, "sha256:433ccac3a0b83c7028a9abd32f633804a8c4e8f33bec8136614b8d1acdcc8e01"),
    "PGS-Root-module.zip": (813143469, 6840768, "sha256:854283fda418191e9a80aa6c124e735e69e8240e4d9897558bfa1c6f69158183"),
    "PGS-Root.apk": (813143416, 6869629, "sha256:6cf205db978202dfedd1d533ec5fdcf31a576681e5f66de815e888de10207e0d"),
    "PGS.json": (813143411, 725, "sha256:15afe2883057bb795f3ba46a3ab2bfbd6f9d0d2892d7ed5825947acfe0745cea"),
    APK: (813143418, 186561192, "sha256:bc31205f45c98261bed514030332d1b2e7584b31e050515138437e0634a71b33"),
    "root-build-info.json": (813143468, 681, "sha256:8aae6451c293d47d25689d73b22933fb30d58afc06e3345d12fa9c7886b6bdfa"),
    "SHA256SUMS.txt": (813143415, 246, "sha256:8e0b145e82f5ef7df5c44231a12eefbc8d4b9d29d2435b0b6367fcf8c14dec35"),
}
BINARIES = (APK, "PGS-Root.apk", "PGS-Root-module.zip")


def require(ok, message):
    if not ok:
        raise ValueError(message)


def gh(*args):
    return json.loads(subprocess.check_output(["gh", "api", *args], timeout=90))


def git(*args):
    return subprocess.check_output(["git", *args], cwd=ROOT, text=True).strip()


def read(path):
    return (ROOT / path).read_text(encoding="utf-8")


def write(path, text):
    (ROOT / path).write_text(text, encoding="utf-8")


def run_state(run_id, path):
    r = gh(f"repos/{REPO}/actions/runs/{run_id}")
    require(r["head_sha"] == SOURCE and r["head_branch"] == "main"
            and r["path"] == path and r["event"] == "push", "Unexpected build run")
    return r


def verify_assets(row, folder):
    assets = retained_asset_identity(row)
    require(set(assets) == set(OLD) and assets[APK][1] > 100_000_000
            and assets[APK][2] != OLD[APK][2], "Incomplete or old draft")
    for name, (aid, size, digest) in assets.items():
        limit = 400_000_000 if name == APK else 50_000_000 if name in BINARIES else 65536
        require(0 < size <= limit, "Unexpected asset size")
        file = folder / name
        with file.open("wb") as out:
            subprocess.run(["gh", "api", "-H", "Accept: application/octet-stream",
                            f"repos/{REPO}/releases/assets/{aid}"],
                           stdout=out, check=True, timeout=180)
        with file.open("rb") as stream:
            actual = hashlib.file_digest(stream, "sha256").hexdigest()
        require(file.stat().st_size == size and "sha256:" + actual == digest, "Asset hash mismatch")
    p, b, r = (json.loads((folder / name).read_text(encoding="utf-8"))
               for name in ("PGS.json", "build-info.json", "root-build-info.json"))
    hashes = {name: assets[name][2][7:] for name in BINARIES}
    expected = {"pgs_version": TAG, "version_code": CODE, "previous_version_code": 2026111610,
                "release_asset": APK, "sha256": hashes[APK], "bytes": assets[APK][1],
                "package": "com.nianticlabs.pokemongo", "game_version": "0.439.0",
                "game_version_code": 2026111602, "signing_certificate_sha256": SIGNER,
                "status": "STATIC_CANDIDATE_CHECKS_PASSED"}
    require(all(p.get(k) == v for k, v in expected.items()) and all(
        p.get(k) is False for k in ("device_tested", "in_place_update_tested", "publish_ready")),
        "Non-root receipt mismatch")
    require(b["source_commit"] == SOURCE and b["apk_version_code"] == CODE
            and b["apk_sha256"] == hashes[APK] and b["device_tested"] is False
            and b["game_version"] == p["game_version"] and b["game_version_code"] == p["game_version_code"]
            and b["input_sha256"] == "c6d3c04c38ca2f2446957633b4fee8c93dcc9cebdbbaddc9cb9651722ef8f54f",
            "Build receipt mismatch")
    require(r["source_commit"] == SOURCE and r["version"] == TAG
            and r["installer_sha256"] == hashes["PGS-Root.apk"]
            and r["module_sha256"] == hashes["PGS-Root-module.zip"]
            and r["signing_certificate_sha256"] == SIGNER
            and r["device_tested"] is False and r["publish_ready"] is False
            and r["target"]["package"] == p["package"]
            and r["target"]["versionName"] == p["game_version"]
            and r["target"]["versionCode"] == p["game_version_code"], "Root receipt mismatch")
    lines = [line.split() for line in (folder / "SHA256SUMS.txt").read_text().splitlines()]
    require(len(lines) == 3 and all(len(x) == 2 for x in lines)
            and {name: digest for digest, name in lines} == hashes, "Checksum manifest mismatch")
    return assets, hashes


def prepare_records(assets, hashes, release_id):
    for path, pt in (("docs/releases/v0.0.7.md", False), ("docs/pt-BR/releases/v0.0.7.md", True)):
        old = read(path)
        section = "## Alterações\n" if pt else "## Changes\n"
        stop = "## Compatibilidade e verificação" if pt else "## Compatibility and verification"
        changes = old.split(section, 1)[1].split(stop, 1)[0]
        if pt:
            note = ("# PGS v0.0.7\n\n## Publicação autorizada para homologação pelo atualizador\n\n"
                    "O responsável autorizou disponibilizar esta candidata assinada antes do teste físico. "
                    "CI Windows/Linux e build completo aprovados; a homologação física continua pendente. "
                    "Não se afirma instalação, login, atualização por cima ou funcionamento real. Recibos intactos.\n\n")
            local = "- PR #97 e #98 incluídas: 11 catálogos de 1428 mensagens; progresso e fundo IV localizados. Detalhes nativos não catalogados mantêm original.\n\n"
            history = "\n## Histórico preservado\n\nPrimeira candidata 2026111610, anterior à PR #97, arquivada sem publicar: "
        else:
            note = ("# PGS v0.0.7\n\n## Owner-authorized updater acceptance release\n\n"
                    "The owner authorized distribution via the updater before physical testing. "
                    "Windows/Linux CI and the complete signed build passed; physical-device acceptance remains pending. "
                    "No installation, login, in-place update or gameplay acceptance is claimed. Receipts unchanged.\n\n")
            local = "- PR #97 and #98 included: 11 catalogs of 1428 messages; localized progress and IV background. Uncatalogued native details remain in the original language.\n\n"
            history = "\n## Preserved history\n\nFirst candidate 2026111610, preceding PR #97, archived unpublished: "
        note += section + changes + local + stop + "\n\n"
        note += f"- Game / Jogo 0.439.0; Android code {CODE}; source {SOURCE}.\n"
        note += f"- [Build](https://github.com/{REPO}/actions/runs/{RUN}); [CI](https://github.com/{REPO}/actions/runs/{CI}); [PR #98](https://github.com/{REPO}/pull/98).\n"
        for name in BINARIES:
            note += f"- [{name}](https://github.com/{REPO}/releases/download/{TAG}/{name}): {assets[name][1]} bytes; SHA-256 {hashes[name]}.\n"
        note += f"- [SHA256SUMS.txt](https://github.com/{REPO}/releases/download/{TAG}/SHA256SUMS.txt)\n"
        write(path, note + history + "81729bbcf976ec61800ad7d7d8f2801a4c63c346 / bc31205f45c98261bed514030332d1b2e7584b31e050515138437e0634a71b33.\n")
    write("pgs/VERSION", "0.0.7\n")
    write("pgs/PGS_LAST_VERSION_CODE", str(CODE) + "\n")
    write("build-request.json", '{"schema": 1, "enabled": false}\n')
    for path in ("website/src/content.en.js", "website/src/content.pt-BR.js"):
        text = read(path).replace("v0.0.6", TAG)
        text = text.replace("Root device testing was accepted by the owner without separate detailed logs.", "Physical-device acceptance remains pending; updater testing was authorized.")
        text = text.replace("os testes Root no aparelho foram aceitos pelo responsável, sem registros detalhados separados.", "a homologação física permanece pendente; teste pelo atualizador autorizado.")
        write(path, text)
    for path in ("docs/BUILDING.md", "docs/en/BUILDING.md", "docs/pt-BR/BUILDING.md"):
        text = read(path).replace("v0.0.6", TAG).replace("2026111609", str(CODE)).replace("2026111610", "2026111612")
        text = text.replace("e69ed234a34a106052343ba59b2ea62d1158a8ed72326f82e892ba5479d0ca4e", hashes[APK])
        write(path, text)
    path = "docs/PGS_UPDATE_POLICY.md"
    text = read(path)
    start = text.index("## Referência pública atual — v0.0.6")
    end = text.index("\n", text.index("Os comandos e códigos específicos", start))
    text = text[:start] + f"## Referência pública atual — {TAG}\n\n[PGS {TAG}](https://github.com/{REPO}/releases/tag/{TAG}) — jogo 0.439.0, Android sem Root {CODE}. Publicação autorizada para homologação pelo atualizador; teste físico pendente. Próximo código mínimo: 2026111612." + text[end:]
    old_row = "| **v0.0.6** | Pokémon GO 0.439.0 | **2026111609** |"
    require(old_row in text, "Old ledger row missing")
    write(path, text.replace(old_row, old_row + "\n| **v0.0.7** | Pokémon GO 0.439.0 | **2026111611** |"))
    path = "docs/PGS_AUTO_BUILD.md"
    write(path, read(path) + f"\n## Publication record / Registro de publicação v0.0.7\n\nOwner-authorized updater test, release ID {release_id}, build {RUN}, source {SOURCE}, Android code {CODE}; physical acceptance remains pending. Original draft and receipts unchanged. Pedido de build encerrado.\n")
    git("add", "pgs/VERSION", "pgs/PGS_LAST_VERSION_CODE", "build-request.json",
        "website/src/content.en.js", "website/src/content.pt-BR.js", "docs/releases/v0.0.7.md",
        "docs/pt-BR/releases/v0.0.7.md", "docs/BUILDING.md", "docs/en/BUILDING.md",
        "docs/pt-BR/BUILDING.md", "docs/PGS_UPDATE_POLICY.md", "docs/PGS_AUTO_BUILD.md")
    with (ROOT / "docs/PGS_REMAINING_REFERENCES.json").open("w", encoding="utf-8") as out:
        subprocess.run(["python", "-B", "tools/pgs_reference_inventory.py"], cwd=ROOT, stdout=out, check=True)
    git("add", "docs/PGS_REMAINING_REFERENCES.json")
    for pattern in ("test_pgs_release_notes.py", "test_pgs_website_release.py", "test_pgs_build_request.py"):
        subprocess.run(["python", "-B", "-m", "unittest", "discover", "-s", "tools", "-p", pattern], cwd=ROOT, check=True)
    subprocess.run(["python", "-B", "-m", "unittest", "discover", "-s", "pgs/test",
                    "-p", "test_pgs_reference_inventory.py"], cwd=ROOT, check=True)


def main():
    require(os.environ.get("GITHUB_REPOSITORY") == REPO and os.environ.get("GITHUB_REF") == "refs/heads/main",
            "Unauthorized repository or branch")
    build = run_state(RUN, ".github/workflows/pgs-build.yml")
    if build["status"] != "completed":
        print("Exact build not yet complete; workflow_run will re-evaluate.")
        return
    require(build["conclusion"] == "success", "Signed build did not pass")
    for _ in range(60):
        ci = run_state(CI, ".github/workflows/ci.yml")
        if ci["status"] == "completed":
            break
        time.sleep(10)
    require(ci["status"] == "completed" and ci["conclusion"] == "success", "Merged source checks must pass")
    require(git("merge-base", SOURCE, "HEAD") == SOURCE, "Authorized source absent from main")
    archive = gh(f"repos/{REPO}/releases/463524566")
    require(archive["draft"] is True and archive["tag_name"] == "archive/v0.0.7-code-2026111610"
            and archive["target_commitish"] == "81729bbcf976ec61800ad7d7d8f2801a4c63c346"
            and retained_asset_identity(archive) == OLD, "Archived draft changed")
    rows = gh("--paginate", "--slurp", f"repos/{REPO}/releases?per_page=100")
    matches = [r for page in rows for r in page if r["tag_name"] == TAG]
    require(len(matches) == 1, "Expected one exact new release")
    row = matches[0]
    require(row["id"] != archive["id"] and row["target_commitish"] == SOURCE and row["prerelease"] is False,
            "Candidate source mismatch")
    latest = gh(f"repos/{REPO}/releases/latest")
    require(latest["id"] == (461306036 if row["draft"] else row["id"])
            and latest["tag_name"] == ("v0.0.6" if row["draft"] else TAG), "Public baseline changed")
    with tempfile.TemporaryDirectory() as tmp:
        folder = Path(tmp)
        assets, hashes = verify_assets(row, folder)
        if read("pgs/VERSION").strip() == "0.0.7":
            require(row["draft"] is False and read("pgs/PGS_LAST_VERSION_CODE").strip() == str(CODE)
                    and json.loads(read("build-request.json")) == {"schema": 1, "enabled": False},
                    "Published ledger mismatch")
            print("Publication and ledger already verified.")
            return
        require(read("pgs/VERSION").strip() == "0.0.6" and read("pgs/PGS_LAST_VERSION_CODE").strip() == "2026111609"
                and json.loads(read("build-request.json")) == json.loads(git("show", SOURCE + ":build-request.json")),
                "Ledger or authorized build request changed")
        head = git("rev-parse", "HEAD")
        require(git("ls-remote", "origin", "refs/heads/main").split()[0] == head, "Main advanced")
        prepare_records(assets, hashes, row["id"])
        notes = folder / "notes.md"
        notes.write_text(render(TAG), encoding="utf-8")
        require(git("ls-remote", "origin", "refs/heads/main").split()[0] == head, "Main advanced")
        current = gh(f"repos/{REPO}/releases/{row['id']}")
        require(current["draft"] == row["draft"] and current["tag_name"] == TAG
                and current["target_commitish"] == SOURCE and retained_asset_identity(current) == assets,
                "Candidate changed")
        if row["draft"]:
            result = gh("--method", "PATCH", f"repos/{REPO}/releases/{row['id']}",
                        "-F", "draft=false", "-F", "prerelease=false", "-f", "make_latest=true",
                        "-f", "name=PGS v0.0.7", "-F", "body=@" + str(notes))
            require(result["draft"] is False and retained_asset_identity(result) == assets, "Release response mismatch")
        latest = gh(f"repos/{REPO}/releases/latest")
        require(latest["id"] == row["id"] and latest["tag_name"] == TAG
                and latest["draft"] is False and latest["prerelease"] is False
                and retained_asset_identity(latest) == assets and all(
                    a["browser_download_url"] == f"https://github.com/{REPO}/releases/download/{TAG}/{a['name']}"
                    for a in latest["assets"]), "Updater latest release mismatch")
        git("config", "user.name", "github-actions[bot]")
        git("config", "user.email", "41898282+github-actions[bot]@users.noreply.github.com")
        git("commit", "-m", "Record owner-authorized v0.0.7 updater test publication")
        git("push", "origin", "HEAD:refs/heads/main")
        print("Exact candidate published; physical acceptance remains pending.")


if __name__ == "__main__":
    main()
