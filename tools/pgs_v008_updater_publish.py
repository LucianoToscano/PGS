"""Publish only the exact owner-authorized v0.0.8 updater acceptance candidate.

The --check-only mode verifies actual retained bytes; --rehearse-records is PR-only and offline.
No E5 or physical acceptance is implied. Historical candidates remain immutable.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import subprocess
import tempfile

from pgs_candidate_draft import retained_asset_identity, SIGNER
from pgs_release_notes import render

REPO = "LucianoToscano/PGS"
SOURCE = "02abbc29db65f3971138daba7cee9b84ddd8f5a0"
RUN = 46490361186
CI = 46490360986
TAG = "v0.0.8"
CODE = 2026111614
APK = "PGS.v0.0.8.apk"
RELEASE_ID = 463816700
PREVIOUS_ID = 463597891
ARCHIVE_ID = 463671641
ARCHIVE_SOURCE = "4e4afe64d118e8e94cf864ef684ea19d330a7126"
PREVIOUS_SHA = "551b02f334cd000c5afddce3802f0104c90628e44d95f8bf31ae09fe3785f115"
ROOT = Path(__file__).resolve().parents[1]
OLD = {
    "build-info.json": (813591254, 460, "sha256:0ed02a0b23ab61abf6b9b93c99c2f1eada8c8353694932a768ef10d6583685e9"),
    "PGS-Root-module.zip": (813591311, 6863894, "sha256:111f1c04651b29ba11752bef47f2885ae64cf5194503fb52e2a2019c5bd1ef8f"),
    "PGS-Root.apk": (813591253, 6894205, "sha256:0f21c578c47687869087aaafff7e34e1c6477efb36a2397ed09e111e3852b555"),
    "PGS.json": (813591255, 725, "sha256:4355b5bd4a4803b069d49442f77ab6e5aefb2c45a66bffe3aa3c042e32a07b47"),
    "PGS.v0.0.8.apk": (813591251, 186585768, "sha256:eceb935b4da3ac2638399703dc67a896032b1d5682fc5f2e798fd600ca2c8c89"),
    "root-build-info.json": (813591309, 681, "sha256:e7fc63b2b9e50ed0495c3659442e36779ed40d3f2a0050b764da7e0c560e7ffe"),
    "SHA256SUMS.txt": (813591252, 246, "sha256:574683ee42964895f2a8aad86b0715e5a2c0b69346f3a0ab15dba97ffa21ce26"),
}
EXPECTED = {
    "build-info.json": (814032629, 460, "sha256:99208d11ec8691f5b8cbd87863de2d8071e0c0f176d3d12f1c50860aed684ba0"),
    "PGS-Root-module.zip": (814032682, 6864928, "sha256:5bad3b20823b7569db494f58ea1ca0077601ac773fb9fdca970312912578617a"),
    "PGS-Root.apk": (814032627, 6894205, "sha256:06b1a411f058679576df894b3d9b793f33882aa7ab4a89bb15a020af400ef492"),
    "PGS.json": (814032628, 725, "sha256:c90893653f4e02597200eab551b4cc11234d24e08a86feea5783f41fb3bf8fb1"),
    "PGS.v0.0.8.apk": (814032630, 186585768, "sha256:f43aaba1d1fdaa7010d83d54e86584c5aae85aed53478684d8fa70a2c7893229"),
    "root-build-info.json": (814032677, 681, "sha256:e47cd32c93ffb430212bdb5804d9cd83e87f61a924da466a1f5a715a4ba4817b"),
    "SHA256SUMS.txt": (814032636, 246, "sha256:0dc20b5f97a0ee12b392d7bcde30294601661e6e4a86682afe31e9dca5a4faaf"),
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
    require(assets == EXPECTED and assets[APK][1] > 100_000_000, "Exact asset identity mismatch")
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
    expected = {"pgs_version": TAG, "version_code": CODE, "previous_version_code": 2026111613,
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



def prepare_records(assets, hashes):
    changes = {
        False: [
            "PR #101 / Central #312: defensive GPS input validation; original callbacks preserved.",
            "PR #102 / Central #300: statistics history integrity and retention.",
            "PR #104 / Central #233: collapsible map filters; existing filters and account preferences preserved.",
            "PR #105 / Central #301: defensive per-profile statistics isolation and persistence.",
            "PR #106 and #107 / Central #314: export integrity, atomic local replacement and explicit Java regression gate.",
        ],
        True: [
            "PR #101 / Central #312: validação defensiva dos dados GPS, preservando os callbacks originais.",
            "PR #102 / Central #300: integridade e retenção do histórico de estatísticas.",
            "PR #104 / Central #233: filtros recolhíveis no mapa, preservando filtros e preferências existentes.",
            "PR #105 / Central #301: isolamento defensivo e persistencia das estatísticas por perfil.",
            "PR #106 e #107 / Central #314: integridade das exportações, substituição atômica local e gate explícito da regressão Java.",
        ],
    }
    for pt, path in ((False, "docs/releases/v0.0.8.md"), (True, "docs/pt-BR/releases/v0.0.8.md")):
        require(not (ROOT / path).exists(), "Unexpected existing release notes: " + path)
        note = "# PGS v0.0.8\n\n"
        if pt:
            note += ("## Candidata disponibilizada para homologação pelo atualizador\n\n"
                     "O responsável autorizou o teste direto enquanto o uso for exclusivo. "
                     "CI e build assinada aprovados; homologação física E5 pendente. "
                     "Não se afirma instalação, login, funcionamento individual ou testes Root em aparelho. "
                     "Recibos originais intactos.\n\n## Alterações\n\n")
        else:
            note += ("## Owner-authorized updater acceptance candidate\n\n"
                     "The owner authorized direct updater testing while usage remains exclusive. "
                     "CI and signed build passed; physical E5 acceptance is pending. "
                     "No installation, login, individual feature or Root device acceptance is claimed. "
                     "Original receipts remain unchanged.\n\n## Changes\n\n")
        note += "".join("- " + line + "\n" for line in changes[pt])
        note += "\n## " + ("Compatibilidade e verificação" if pt else "Compatibility and verification") + "\n\n"
        note += f"- Game / Jogo 0.439.0; Android code {CODE}; source {SOURCE}.\n"
        note += f"- [Build](https://github.com/{REPO}/actions/runs/{RUN}); [CI](https://github.com/{REPO}/actions/runs/{CI}).\n"
        for name in BINARIES:
            note += f"- [{name}](https://github.com/{REPO}/releases/download/{TAG}/{name}): {assets[name][1]} bytes; SHA-256 {hashes[name]}.\n"
        note += f"- [SHA256SUMS.txt](https://github.com/{REPO}/releases/download/{TAG}/SHA256SUMS.txt)\n"
        note += "\n## " + ("Histórico preservado" if pt else "Preserved history") + "\n\n"
        note += "- 2026111612: archived draft 463639773; SHA-256 772cad311a9fe682ebb20f45971090b294c4b3929570ee4577ecd18782120c7c.\n"
        note += f"- 2026111613: archived draft {ARCHIVE_ID}; SHA-256 {OLD[APK][2][7:]}.\n"
        write(path, note)
    write("pgs/VERSION", "0.0.8\n")
    write("pgs/PGS_LAST_VERSION_CODE", str(CODE) + "\n")
    write("build-request.json", '{"schema": 1, "enabled": false}\n')
    for path in ("website/src/content.en.js", "website/src/content.pt-BR.js"):
        content = read(path).replace("v0.0.7", TAG)
        content = content.replace("The non-root in-app update was confirmed by the owner; separate Root device testing remains unverified.",
                                  "Owner-authorized updater testing is available; physical acceptance remains pending.")
        content = content.replace("O respons\u00e1vel confirmou a atualiza\u00e7\u00e3o interna sem Root; testes Root em aparelho permanecem n\u00e3o verificados.",
                                  "Teste pelo atualizador autorizado pelo respons\u00e1vel; homologa\u00e7\u00e3o f\u00edsica pendente.")
        write(path, content)
    for path in ("docs/BUILDING.md", "docs/en/BUILDING.md", "docs/pt-BR/BUILDING.md"):
        lines = []
        for line in read(path).splitlines(keepends=True):
            if "one-version exception" in line or "exce\u00e7\u00e3o \u00fanica" in line:
                line = line.split(" The v0.0.7")[0].split(" A publica\u00e7\u00e3o antecipada")[0].rstrip() + (
                    " A candidata pode ser entregue pelo atualizador para homologação direta após gates técnicos, enquanto houver uso exclusivo; E5 exige confirmação física.\n" if "/pt-BR/" in path else
                    " While usage remains exclusive, a technically verified candidate may be delivered through the updater for direct acceptance; E5 requires physical confirmation.\n")
            elif "publication workflow is pinned" not in line:
                line = line.replace("v0.0.7", TAG).replace("2026111611", str(CODE)).replace("2026111612", str(CODE + 1)).replace(PREVIOUS_SHA, hashes[APK])
            lines.append(line)
        write(path, "".join(lines))
    path = "docs/PGS_UPDATE_POLICY.md"
    content = read(path)
    start = content.index("## Refer\u00eancia p\u00fablica atual")
    end = content.index("## Vers\u00f5es Android", start)
    content = content[:start] + (
        f"## Refer\u00eancia p\u00fablica atual \u2014 {TAG}\n\n"
        f"[PGS {TAG}](https://github.com/{REPO}/releases/tag/{TAG}) \u2014 jogo 0.439.0, Android sem Root {CODE}. "
        "Candidata entregue pelo atualizador para homologação direta; E5 pendente. "
        f"Próximo código mínimo: {CODE + 1}.\n\n"
    ) + content[end:]
    old_row = "| **v0.0.7** | Pok\u00e9mon GO 0.439.0 | **2026111611** |"
    require(content.count(old_row) == 1, "Previous public ledger row missing")
    content = content.replace(old_row, old_row + f"\n| **{TAG}** | Pok\u00e9mon GO 0.439.0 | **{CODE}** |")
    content = content.replace("Sem evid\u00eancia de teste f\u00edsico, uma build s\u00f3 pode ser marcada como **candidata ou draft**, nunca como instala\u00e7\u00e3o e gameplay confirmados.",
                              "Sem evid\u00eancia de teste f\u00edsico, uma build permanece **candidata**, mesmo quando disponibilizada pelo atualizador para homologação direta autorizada; nunca significa instalação e gameplay confirmados.")
    write(path, content)
    path = "docs/PGS_AUTO_BUILD.md"
    content = read(path)
    content = content.replace("Only approve a release and advance the version ledger after device testing and explicit authorization.",
                              "Under the 2026-11-30 exclusive-owner testing policy, a technically verified candidate can be delivered through the updater and its signed code recorded before E5; physical acceptance remains a separate gate.")
    content = content.replace("A publica\u00e7\u00e3o e a atualiza\u00e7\u00e3o do registro de vers\u00f5es exigem aprova\u00e7\u00e3o separada e teste no aparelho.",
                              "Pela diretriz de uso exclusivo de 30/11/2026, a candidata verificada pode ser entregue pelo atualizador e seu código assinado registrado antes do E5, que exige confirmação no aparelho.")
    content += (f"\n## Publication record / Registro de publicação {TAG}\n\n"
                f"Owner-authorized updater acceptance candidate, release ID {RELEASE_ID}, build {RUN}, source {SOURCE}, Android code {CODE}; E5 remains pending. "
                "Historical drafts and receipts unchanged. Build request disabled.\n")
    write(path, content)
    git("add", "pgs/VERSION", "pgs/PGS_LAST_VERSION_CODE", "build-request.json",
        "website/src/content.en.js", "website/src/content.pt-BR.js", "docs/releases/v0.0.8.md",
        "docs/pt-BR/releases/v0.0.8.md", "docs/BUILDING.md", "docs/en/BUILDING.md",
        "docs/pt-BR/BUILDING.md", "docs/PGS_UPDATE_POLICY.md", "docs/PGS_AUTO_BUILD.md")
    with (ROOT / "docs/PGS_REMAINING_REFERENCES.json").open("w", encoding="utf-8") as out:
        subprocess.run(["python", "-B", "tools/pgs_reference_inventory.py"], cwd=ROOT, stdout=out, check=True)
    git("add", "docs/PGS_REMAINING_REFERENCES.json")
    for pattern in ("test_pgs_release_notes.py", "test_pgs_website_release.py", "test_pgs_build_request.py"):
        subprocess.run(["python", "-B", "-m", "unittest", "discover", "-s", "tools", "-p", pattern], cwd=ROOT, check=True)
    subprocess.run(["python", "-B", "-m", "unittest", "discover", "-s", "pgs/test",
                    "-p", "test_pgs_reference_inventory.py"], cwd=ROOT, check=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    modes = parser.add_mutually_exclusive_group()
    modes.add_argument("--check-only", action="store_true")
    modes.add_argument("--rehearse-records", action="store_true")
    args = parser.parse_args()
    require(os.environ.get("GITHUB_REPOSITORY") == REPO, "Unexpected repository")
    if args.rehearse_records:
        # A read-only pull-request token cannot read draft releases (HTTP 403).
        # Rehearse the records with pinned metadata, never pretend to verify bytes.
        # The write-authorized main job must still verify every real byte and receipt.
        require(os.environ.get("GITHUB_EVENT_NAME") == "pull_request", "Record rehearsal is PR-only")
        require(git("merge-base", SOURCE, "HEAD") == SOURCE, "Candidate source absent")
        require(read("pgs/VERSION").strip() == "0.0.7"
                and read("pgs/PGS_LAST_VERSION_CODE").strip() == "2026111611"
                and json.loads(read("build-request.json")) == json.loads(git("show", SOURCE + ":build-request.json")),
                "Public ledger or original build request changed")
        hashes = {name: EXPECTED[name][2][7:] for name in BINARIES}
        prepare_records(EXPECTED, hashes)
        notes = render(TAG)
        require(notes.count("# PGS v0.0.8") == 2 and all(h in notes for h in hashes.values()),
                "Bilingual record rehearsal mismatch")
        print("Record rehearsal passed with pinned metadata; real asset verification is mandatory on main before publication.")
        return
    if not args.check_only:
        require(os.environ.get("GITHUB_REF") == "refs/heads/main", "Publication requires main")
    for run_id, path in ((RUN, ".github/workflows/pgs-build.yml"), (CI, ".github/workflows/ci.yml")):
        run = run_state(run_id, path)
        require(run["status"] == "completed" and run["conclusion"] == "success", "Exact run has not passed")
    require(git("merge-base", SOURCE, "HEAD") == SOURCE, "Candidate source absent from checked-out history")
    archive = gh(f"repos/{REPO}/releases/{ARCHIVE_ID}")
    require(archive["draft"] is True and archive["tag_name"] == "archive/v0.0.8-code-2026111613"
            and archive["target_commitish"] == ARCHIVE_SOURCE and retained_asset_identity(archive) == OLD,
            "Archived candidate changed")
    previous = gh(f"repos/{REPO}/releases/{PREVIOUS_ID}")
    require(previous["draft"] is False and previous["tag_name"] == "v0.0.7"
            and retained_asset_identity(previous)["PGS.v0.0.7.apk"][2] == "sha256:" + PREVIOUS_SHA,
            "Previous public candidate changed")
    rows = gh("--paginate", "--slurp", f"repos/{REPO}/releases?per_page=100")
    matches = [row for page in rows for row in page if row["tag_name"] == TAG]
    require(len(matches) == 1, "Expected exactly one candidate")
    row = matches[0]
    require(row["id"] == RELEASE_ID and row["target_commitish"] == SOURCE
            and row["prerelease"] is False and retained_asset_identity(row) == EXPECTED, "Exact candidate mismatch")
    latest = gh(f"repos/{REPO}/releases/latest")
    require(latest["id"] == (PREVIOUS_ID if row["draft"] else RELEASE_ID), "Unexpected latest release")
    with tempfile.TemporaryDirectory() as tmp:
        folder = Path(tmp)
        assets, hashes = verify_assets(row, folder)
        if read("pgs/VERSION").strip() == "0.0.8":
            require(row["draft"] is False and read("pgs/PGS_LAST_VERSION_CODE").strip() == str(CODE)
                    and json.loads(read("build-request.json")) == {"schema": 1, "enabled": False},
                    "Published ledger mismatch")
            print("Exact published ledger already verified.")
            return
        require(read("pgs/VERSION").strip() == "0.0.7"
                and read("pgs/PGS_LAST_VERSION_CODE").strip() == "2026111611"
                and json.loads(read("build-request.json")) == json.loads(git("show", SOURCE + ":build-request.json")),
                "Public ledger or original build request changed")
        head = git("rev-parse", "HEAD")
        if not args.check_only:
            require(git("ls-remote", "origin", "refs/heads/main").split()[0] == head, "Main advanced")
        prepare_records(assets, hashes)
        notes = folder / "notes.md"
        notes.write_text(render(TAG), encoding="utf-8")
        if args.check_only:
            print("Exact bytes, receipts and publication record rehearsal passed; no release or push.")
            return
        require(git("ls-remote", "origin", "refs/heads/main").split()[0] == head, "Main advanced")
        current = gh(f"repos/{REPO}/releases/{RELEASE_ID}")
        require(current["draft"] == row["draft"] and current["tag_name"] == TAG
                and current["target_commitish"] == SOURCE and retained_asset_identity(current) == EXPECTED,
                "Candidate changed during checks")
        if row["draft"]:
            result = gh("--method", "PATCH", f"repos/{REPO}/releases/{RELEASE_ID}",
                        "-F", "draft=false", "-F", "prerelease=false", "-f", "make_latest=true",
                        "-f", "name=PGS v0.0.8 - homologação", "-F", "body=@" + str(notes))
            require(result["draft"] is False and retained_asset_identity(result) == EXPECTED, "Release response mismatch")
        latest = gh(f"repos/{REPO}/releases/latest")
        require(latest["id"] == RELEASE_ID and latest["tag_name"] == TAG
                and latest["draft"] is False and latest["prerelease"] is False
                and retained_asset_identity(latest) == EXPECTED and all(
                    a["browser_download_url"] == f"https://github.com/{REPO}/releases/download/{TAG}/{a['name']}"
                    for a in latest["assets"]), "Updater latest release mismatch")
        git("config", "user.name", "github-actions[bot]")
        git("config", "user.email", "41898282+github-actions[bot]@users.noreply.github.com")
        git("commit", "-m", "Record exact v0.0.8 updater acceptance candidate")
        git("push", "origin", "HEAD:refs/heads/main")
        print("Exact candidate published; physical acceptance remains pending.")


if __name__ == "__main__":
    main()
