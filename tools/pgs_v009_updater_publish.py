"""Publish only the exact owner-authorized v0.0.9 updater acceptance candidate.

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
import time

from pgs_candidate_draft import retained_asset_identity, SIGNER
from pgs_release_notes import render

REPO = "LucianoToscano/PGS"
SOURCE = "1dee4265736585367795b75bc47af1f7d0b994a5"
RUN = 46565662816
CI = 46564521728
TAG = "v0.0.9"
CODE = 2026111616
APK = "PGS.v0.0.9.apk"
RELEASE_ID = 0
PREVIOUS_ID = 463816700
ARCHIVE_ID = 464076293
ARCHIVE_SOURCE = "af5efb2a8a5705741a6dec01be980741e6293f99"
PREVIOUS_SHA = "f43aaba1d1fdaa7010d83d54e86584c5aae85aed53478684d8fa70a2c7893229"
ROOT = Path(__file__).resolve().parents[1]
OLD = {
    "build-info.json": (814923344, 460, "sha256:a2d91440b82098793ff811f3c9090241a823884602d824c03288e5bef0788dd0"),
    "PGS-Root-module.zip": (814923354, 7268208, "sha256:f7247d0c9da8aae677d7ef338d407a3774022bd93beae65da8aeb93f92517ea8"),
    "PGS-Root.apk": (814923336, 7295613, "sha256:4801f39f74802d0bf9ae5a721cf9cf9ce009d35382a2ac647145fcbb5bcdcd28"),
    "PGS.json": (814923347, 725, "sha256:b1aceea3bb43d67b32ee2d6e18697f99d16fc820cd07b0704b304be02074cae2"),
    "PGS.v0.0.9.apk": (814923339, 186987177, "sha256:2e97db8cb52734811d1048adce03e59f2eaaa264c1512652c2eceab3ed25644c"),
    "root-build-info.json": (814923356, 681, "sha256:1552710e3ea205d87ff88ea66725d8a4930e8ec5d4847c3a0155ab9fcf95dc0f"),
    "SHA256SUMS.txt": (814923342, 246, "sha256:211981ed745eeaaac57e91612c3e5dc9ed585932ab556e5778a90a9db35cdba9"),
}
EXPECTED = {}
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
    require(assets == EXPECTED and set(assets) == set(OLD) and assets[APK][1] > 100_000_000
            and assets[APK][2] != OLD[APK][2], "Exact asset identity mismatch")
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
    expected = {"pgs_version": TAG, "version_code": CODE, "previous_version_code": 2026111615,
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
            "Upstream v0.3.10: experimental Egg Preview, Vivillon postcards, AutoWalk route continuity and notification choice, updater Downloads fallback (PR #113).",
            "Temporary LiveShare client (PR #121): first-use notice, virtual position and catches, optional nickname, persistent disable and deletion. External server not audited; own server development remains separate.",
            "Updater startup and hourly checks, 30-minute retry, manual check and persisted result (PR #111).",
            "Additional improvements merged in PRs #109, #110, #112, #114, #115, #117, #118, #119, including aggregate statistics and GPX safeguards.",
            "Eleven language catalogs; existing Android package and signing identity preserved.",
        ],
        True: [
            "Base v0.3.10: previsão experimental de ovos, cartões Vivillon, continuidade do AutoWalk e escolha de notificações, fallback do atualizador para Downloads (PR #113).",
            "LiveShare temporário (PR #121): aviso inicial, posição virtual e capturas, apelido opcional, desligamento persistente e exclusão. Servidor externo não auditado; desenvolvimento do próprio servidor separado.",
            "Atualizador: consulta ao abrir, consulta horária, nova tentativa em 30 minutos, consulta manual e resultado persistente (PR #111).",
            "Outras melhorias mescladas nas PRs #109, #110, #112, #114, #115, #117, #118, #119, incluindo estatísticas agregadas e proteções GPX.",
            "Onze catálogos de idioma; pacote e identidade de assinatura preservados.",
        ],
    }
    for pt, path in ((False, "docs/releases/v0.0.9.md"), (True, "docs/pt-BR/releases/v0.0.9.md")):
        require(not (ROOT / path).exists(), "Unexpected existing release notes: " + path)
        note = "# PGS v0.0.9\n\n"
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
        note += f"- 2026111615: archived draft {ARCHIVE_ID}; SHA-256 {OLD[APK][2][7:]}.\n"
        write(path, note)
    write("pgs/VERSION", "0.0.9\n")
    write("pgs/PGS_LAST_VERSION_CODE", str(CODE) + "\n")
    write("build-request.json", '{"schema": 1, "enabled": false}\n')
    for path in ("website/src/content.en.js", "website/src/content.pt-BR.js"):
        content = read(path).replace("v0.0.8", TAG)
        content = content.replace("The non-root in-app update was confirmed by the owner; separate Root device testing remains unverified.",
                                  "Owner-authorized updater testing is available; physical acceptance remains pending.")
        content = content.replace("O respons\u00e1vel confirmou a atualiza\u00e7\u00e3o interna sem Root; testes Root em aparelho permanecem n\u00e3o verificados.",
                                  "Teste pelo atualizador autorizado pelo respons\u00e1vel; homologa\u00e7\u00e3o f\u00edsica pendente.")
        write(path, content)
    for path in ("docs/BUILDING.md", "docs/en/BUILDING.md", "docs/pt-BR/BUILDING.md"):
        lines = []
        for line in read(path).splitlines(keepends=True):
            if "one-version exception" in line or "exce\u00e7\u00e3o \u00fanica" in line:
                line = line.split(" The v0.0.8")[0].split(" A publica\u00e7\u00e3o antecipada")[0].rstrip() + (
                    " A candidata pode ser entregue pelo atualizador para homologação direta após gates técnicos, enquanto houver uso exclusivo; E5 exige confirmação física.\n" if "/pt-BR/" in path else
                    " While usage remains exclusive, a technically verified candidate may be delivered through the updater for direct acceptance; E5 requires physical confirmation.\n")
            elif "publication workflow is pinned" not in line:
                line = line.replace("v0.0.8", TAG).replace("2026111614", str(CODE)).replace("2026111615", str(CODE + 1)).replace(PREVIOUS_SHA, hashes[APK])
            lines.append(line)
        write(path, "".join(lines))
    path = "docs/PGS_UPDATE_POLICY.md"
    content = read(path)
    start = content.index("## Refer\u00eancia p\u00fablica atual")
    end = content.index("## Release, Central", start)
    content = content[:start] + (
        f"## Refer\u00eancia p\u00fablica atual \u2014 {TAG}\n\n"
        f"[PGS {TAG}](https://github.com/{REPO}/releases/tag/{TAG}) \u2014 jogo 0.439.0, Android sem Root {CODE}. "
        "Candidata entregue pelo atualizador para homologação direta; E5 pendente. "
        f"Próximo código mínimo: {CODE + 1}.\n\n"
    ) + content[end:]
    old_row = "| **v0.0.8** | Pok\u00e9mon GO 0.439.0 | **2026111614** |"
    require(content.count(old_row) == 1, "Previous public ledger row missing")
    content = content.replace(old_row, old_row + f"\n| **{TAG}** | Pok\u00e9mon GO 0.439.0 | **{CODE}** |")
    content = content.replace("Sem evid\u00eancia de teste f\u00edsico, uma build s\u00f3 pode ser marcada como **candidata ou draft**, nunca como instala\u00e7\u00e3o e gameplay confirmados.",
                              "Sem evid\u00eancia de teste f\u00edsico, uma build permanece **candidata**, mesmo quando disponibilizada pelo atualizador para homologação direta autorizada; nunca significa instalação e gameplay confirmados.")
    write(path, content)
    path = "docs/PGS_AUTO_BUILD.md"
    content = read(path)
    content += (f"\n## Publication record / Registro de publicação {TAG}\n\n"
                f"Owner-authorized updater acceptance candidate, release ID {RELEASE_ID}, build {RUN}, source {SOURCE}, Android code {CODE}; E5 remains pending. "
                "Historical drafts and receipts unchanged. Build request disabled.\n")
    write(path, content)
    git("add", "pgs/VERSION", "pgs/PGS_LAST_VERSION_CODE", "build-request.json",
        "website/src/content.en.js", "website/src/content.pt-BR.js", "docs/releases/v0.0.9.md",
        "docs/pt-BR/releases/v0.0.9.md", "docs/BUILDING.md", "docs/en/BUILDING.md",
        "docs/pt-BR/BUILDING.md", "docs/PGS_UPDATE_POLICY.md", "docs/PGS_AUTO_BUILD.md")
    with (ROOT / "docs/PGS_REMAINING_REFERENCES.json").open("w", encoding="utf-8") as out:
        subprocess.run(["python", "-B", "tools/pgs_reference_inventory.py"], cwd=ROOT, stdout=out, check=True)
    git("add", "docs/PGS_REMAINING_REFERENCES.json")
    for pattern in ("test_pgs_release_notes.py", "test_pgs_website_release.py", "test_pgs_build_request.py"):
        subprocess.run(["python", "-B", "-m", "unittest", "discover", "-s", "tools", "-p", pattern], cwd=ROOT, check=True)
    subprocess.run(["python", "-B", "-m", "unittest", "discover", "-s", "pgs/test",
                    "-p", "test_pgs_reference_inventory.py"], cwd=ROOT, check=True)


def wait_for_exact_runs():
    global CI
    for _ in range(90):
        build = run_state(RUN, ".github/workflows/pgs-build.yml")
        rows = gh(f"repos/{REPO}/actions/workflows/ci.yml/runs?head_sha={SOURCE}&branch=main&event=push&per_page=100")
        matches = [r for r in rows["workflow_runs"] if r["head_sha"] == SOURCE and r["head_branch"] == "main"
                   and r["event"] == "push" and r["path"] == ".github/workflows/ci.yml"]
        require(len(matches) <= 1, "Ambiguous merged source CI")
        ci = matches[0] if matches else None
        if build["status"] == "completed" and build["conclusion"] != "success":
            raise ValueError("Exact signed build failed")
        if ci and ci["status"] == "completed" and ci["conclusion"] != "success":
            raise ValueError("Exact merged source CI failed")
        if build["status"] == "completed" and ci and ci["status"] == "completed":
            CI = ci["id"]
            require(run_state(CI, ".github/workflows/ci.yml")["conclusion"] == "success", "CI mismatch")
            return
        time.sleep(10)
    raise ValueError("Exact build or merged source CI did not complete")

def check_receipt_artifact(folder):
    receipt_dir = folder / "run-receipts"
    receipt_dir.mkdir()
    subprocess.run(["gh", "run", "download", str(RUN), "--repo", REPO,
                    "--name", "PGS-v0.0.9-validation-receipts", "--dir", str(receipt_dir)],
                   check=True, timeout=120)
    for name in ("PGS.json", "build-info.json"):
        require((receipt_dir / name).read_bytes() == (folder / name).read_bytes(),
                "Retained receipt differs from exact signed-build artifact")
    require((receipt_dir / "SHA256SUMS.txt").read_text().split() ==
            [EXPECTED[APK][2][7:], "PGS.apk"], "Signed-build checksum mismatch")

def main():
    global RELEASE_ID, EXPECTED
    parser = argparse.ArgumentParser(description=__doc__)
    modes = parser.add_mutually_exclusive_group()
    modes.add_argument("--check-only", action="store_true")
    modes.add_argument("--rehearse-records", action="store_true")
    args = parser.parse_args()
    require(os.environ.get("GITHUB_REPOSITORY") == REPO, "Unexpected repository")
    require(git("merge-base", SOURCE, "HEAD") == SOURCE, "Candidate source absent")
    if args.rehearse_records:
        require(os.environ.get("GITHUB_EVENT_NAME") == "pull_request", "Record rehearsal is PR-only")
        require(read("pgs/VERSION").strip() == "0.0.8"
                and read("pgs/PGS_LAST_VERSION_CODE").strip() == "2026111614"
                and json.loads(read("build-request.json")) == json.loads(git("show", SOURCE + ":build-request.json")),
                "Public ledger or original build request changed")
        RELEASE_ID = 1
        EXPECTED = {
            "build-info.json": (1, 725, "sha256:" + "1" * 64),
            "PGS-Root-module.zip": (2, 7268208, "sha256:" + "2" * 64),
            "PGS-Root.apk": (3, 7295613, "sha256:" + "3" * 64),
            "PGS.json": (4, 725, "sha256:" + "4" * 64),
            "PGS.v0.0.9.apk": (5, 186987177, "sha256:" + "5" * 64),
            "root-build-info.json": (6, 725, "sha256:" + "6" * 64),
            "SHA256SUMS.txt": (7, 725, "sha256:" + "7" * 64),
        }
        hashes = {name: EXPECTED[name][2][7:] for name in BINARIES}
        prepare_records(EXPECTED, hashes)
        notes = render(TAG)
        require(notes.count("# PGS v0.0.9") == 2 and all(h in notes for h in hashes.values()),
                "Bilingual record rehearsal mismatch")
        print("Offline record rehearsal passed; synthetic metadata, no publication.")
        return
    require(os.environ.get("GITHUB_REF") == "refs/heads/main", "Publication requires main")
    if read("pgs/VERSION").strip() == "0.0.8":
        changed = set(git("diff", "--name-only", SOURCE, "HEAD").splitlines())
        require(changed <= {".github/workflows/pgs-v009-updater-acceptance.yml",
                            "tools/pgs_v009_updater_publish.py", "docs/PGS_REMAINING_REFERENCES.json"},
                "Unbuilt source changes on main")
    wait_for_exact_runs()
    archive = gh(f"repos/{REPO}/releases/{ARCHIVE_ID}")
    require(archive["draft"] is True and archive["tag_name"] == "archive/v0.0.9-code-2026111615"
            and archive["target_commitish"] == ARCHIVE_SOURCE and retained_asset_identity(archive) == OLD,
            "Archived candidate changed")
    previous = gh(f"repos/{REPO}/releases/{PREVIOUS_ID}")
    require(previous["draft"] is False and previous["tag_name"] == "v0.0.8"
            and retained_asset_identity(previous)["PGS.v0.0.8.apk"][2] == "sha256:" + PREVIOUS_SHA,
            "Previous public candidate changed")
    rows = gh("--paginate", "--slurp", f"repos/{REPO}/releases?per_page=100")
    matches = [row for page in rows for row in page if row["tag_name"] == TAG]
    require(len(matches) == 1, "Expected exactly one candidate")
    row = matches[0]
    RELEASE_ID = row["id"]
    EXPECTED = retained_asset_identity(row)
    require(RELEASE_ID != ARCHIVE_ID and row["target_commitish"] == SOURCE
            and row["prerelease"] is False and set(EXPECTED) == set(OLD)
            and EXPECTED[APK][2] != OLD[APK][2], "Exact candidate mismatch")
    latest = gh(f"repos/{REPO}/releases/latest")
    require(latest["id"] == (PREVIOUS_ID if row["draft"] else RELEASE_ID), "Unexpected latest release")
    with tempfile.TemporaryDirectory() as tmp:
        folder = Path(tmp)
        assets, hashes = verify_assets(row, folder)
        check_receipt_artifact(folder)
        if read("pgs/VERSION").strip() == "0.0.9":
            require(row["draft"] is False and read("pgs/PGS_LAST_VERSION_CODE").strip() == str(CODE)
                    and json.loads(read("build-request.json")) == {"schema": 1, "enabled": False},
                    "Published ledger mismatch")
            print("Exact published ledger already verified.")
            return
        require(read("pgs/VERSION").strip() == "0.0.7"
                and read("pgs/PGS_LAST_VERSION_CODE").strip() == "2026111614"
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
                        "-f", "name=PGS v0.0.9 - homologação", "-F", "body=@" + str(notes))
            require(result["draft"] is False and retained_asset_identity(result) == EXPECTED, "Release response mismatch")
        latest = gh(f"repos/{REPO}/releases/latest")
        require(latest["id"] == RELEASE_ID and latest["tag_name"] == TAG
                and latest["draft"] is False and latest["prerelease"] is False
                and retained_asset_identity(latest) == EXPECTED and all(
                    a["browser_download_url"] == f"https://github.com/{REPO}/releases/download/{TAG}/{a['name']}"
                    for a in latest["assets"]), "Updater latest release mismatch")
        git("config", "user.name", "github-actions[bot]")
        git("config", "user.email", "41898282+github-actions[bot]@users.noreply.github.com")
        git("commit", "-m", "Record exact v0.0.9 updater acceptance candidate")
        git("push", "origin", "HEAD:refs/heads/main")
        print("Exact candidate published; physical acceptance remains pending.")


if __name__ == "__main__":
    main()
