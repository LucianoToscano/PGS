"""Publish only the exact owner-authorized v0.0.19 updater acceptance candidate.

The --check-only mode verifies actual retained bytes and rehearses the ledger without publishing.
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
SOURCE = "ae238e04fba3791a8bd577bd0721aef922096056"
RUN = 46825569315
CI = 46825569194
TAG = "v0.0.19"
CODE = 2026111626
APK = "PGS.v0.0.19.apk"
RELEASE_ID = 0
PREVIOUS_ID = 464899560
PREVIOUS_SHA = "5c02fbb2afb28704a23014127c6679b9da3393cb19650bc88f36498feb7e3a05"
ROOT = Path(__file__).resolve().parents[1]
PREVIOUS = {
    "build-info.json": (817776902, 460, "sha256:5470300719496c5c6576cf594b81c4de83d6b1702168a90cb7cd738ecd240f1a"),
    "PGS-Root-module.zip": (817776947, 7516030, "sha256:b2e23c5e714f35d0e766bcae0b0d1a441329e7d577e1410bfd1a14eab95a3594"),
    "PGS-Root.apk": (817776907, 7545470, "sha256:cfb334e5d30e35b3619c3542cfa4ed31d108d282283fc0df70e3c357138019ec"),
    "PGS.json": (817776897, 727, "sha256:dda7ac92fd5088fe44a10c6072476fe8af7ec4a393718dd2534bedb3c3fedadb"),
    "PGS.v0.0.18.apk": (817776893, 187237398, "sha256:5c02fbb2afb28704a23014127c6679b9da3393cb19650bc88f36498feb7e3a05"),
    "root-build-info.json": (817776948, 682, "sha256:43326a5cc3ec292e6a5eee150f8c9f78f31679ef6b69d250de11af4f82dff63d"),
    "SHA256SUMS.txt": (817776894, 247, "sha256:a69119260c23d3fc29a1d682e8af729c635e776ae399997705fa5d18ccdc3588"),
}
EXPECTED = {}  # pinned to the unique retained release only after the exact build passes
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
    require(assets == EXPECTED and set(assets) == {APK, "PGS-Root.apk", "PGS-Root-module.zip", "PGS.json", "build-info.json", "root-build-info.json", "SHA256SUMS.txt"} and assets[APK][1] > 100_000_000
            and assets[APK][2] != "sha256:" + PREVIOUS_SHA, "Exact asset identity mismatch")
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
    expected = {"pgs_version": TAG, "version_code": CODE, "previous_version_code": 2026111625,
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
            "EZ Button Dailies: eight daily tasks with profile-specific completion history; stop and gift outcomes handled explicitly.",
            "VGP+: background filter and separate shiny/high-IV premium rules based on confirmed encounter data.",
            "Quick menu: live Auto throw and game map tap controls, reorder and reset 16 configurable shortcuts; existing gift shortcut preserved.",
            "World map and GPX: route progress and start choices; teleport clipboard prefill; local date, time and UTC offset for favorites.",
            "Auto Rocket: leader party repair and dialog-specific handling; Root update can apply without reboot when the loader matches.",
            "52 additional app messages in 11 languages, synchronized English and Brazilian Portuguese guides, and a production native compile regression test.",
            "Signed candidate for owner homologation; gameplay, visual behavior, installation and Root behavior on a device remain unverified."
        ],
        True: [
            "EZ Button Dailies: oito tarefas diárias com histórico por perfil; interrupções e resultados de presentes tratados explicitamente.",
            "VGP+: filtro de fundos especiais e regras premium independentes para brilhantes e IV alto, com dados confirmados do encontro.",
            "Menu rápido: arremesso automático e toque no mapa com estado ao vivo, reordenação e restauração de 16 atalhos; mantém o atalho de presentes.",
            "Mapa mundial e GPX: progresso da rota e opções de início; teleporte com coordenadas copiadas; data, hora local e UTC nos favoritos.",
            "Auto Rocket: correções da equipe dos líderes e tratamento específico de diálogos; Root permite atualização sem reiniciar quando o loader coincide.",
            "52 novas mensagens em 11 idiomas do aplicativo, guias em inglês e português sincronizados e teste de compilação do código nativo de diárias.",
            "Candidata assinada para homologação pelo proprietário; instalação, comportamento visual, funções individuais e Root em aparelho ainda não verificados."
        ],
    }
    for pt, path in ((False, "docs/releases/v0.0.19.md"), (True, "docs/pt-BR/releases/v0.0.19.md")):
        require(not (ROOT / path).exists(), "Unexpected existing release notes: " + path)
        note = "# PGS v0.0.19\n\n"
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
        note += f"- Previous public release v0.0.18, ID {PREVIOUS_ID}; SHA-256 {PREVIOUS_SHA}.\n"
        write(path, note)
    write("pgs/VERSION", "0.0.19\n")
    write("pgs/PGS_LAST_VERSION_CODE", str(CODE) + "\n")
    write("build-request.json", '{"schema": 1, "enabled": false}\n')
    for path in ("website/src/content.en.js", "website/src/content.pt-BR.js"):
        content = read(path).replace("v0.0.18", TAG)
        content = content.replace("The non-root in-app update was confirmed by the owner; separate Root device testing remains unverified.",
                                  "Owner-authorized updater testing is available; physical acceptance remains pending.")
        content = content.replace("O respons\u00e1vel confirmou a atualiza\u00e7\u00e3o interna sem Root; testes Root em aparelho permanecem n\u00e3o verificados.",
                                  "Teste pelo atualizador autorizado pelo respons\u00e1vel; homologa\u00e7\u00e3o f\u00edsica pendente.")
        write(path, content)
    for path in ("docs/BUILDING.md", "docs/en/BUILDING.md", "docs/pt-BR/BUILDING.md"):
        content = read(path)
        # These files contain only the current baseline; the release notes and history are untouched.
        import re
        substitutions = {"v0.0.18": TAG, "2026111625": str(CODE),
                         "2026111626": str(CODE + 1), PREVIOUS_SHA: hashes[APK]}
        pattern = "|".join(re.escape(k) for k in substitutions)
        write(path, re.sub(pattern, lambda m: substitutions[m.group(0)], content))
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
    old_row = "| **v0.0.18** | Pok\u00e9mon GO 0.439.0 | **2026111625** |"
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
        "website/src/content.en.js", "website/src/content.pt-BR.js", "docs/releases/v0.0.19.md",
        "docs/pt-BR/releases/v0.0.19.md", "docs/BUILDING.md", "docs/en/BUILDING.md",
        "docs/pt-BR/BUILDING.md", "docs/PGS_UPDATE_POLICY.md", "docs/PGS_AUTO_BUILD.md")
    with (ROOT / "docs/PGS_REMAINING_REFERENCES.json").open("w", encoding="utf-8") as out:
        subprocess.run(["python", "-B", "tools/pgs_reference_inventory.py"], cwd=ROOT, stdout=out, check=True)
    git("add", "docs/PGS_REMAINING_REFERENCES.json")
    for pattern in ("test_pgs_release_notes.py", "test_pgs_website_release.py", "test_pgs_build_request.py"):
        subprocess.run(["python", "-B", "-m", "unittest", "discover", "-s", "tools", "-p", pattern], cwd=ROOT, check=True)
    subprocess.run(["python", "-B", "-m", "unittest", "discover", "-s", "pgs/test",
                    "-p", "test_pgs_reference_inventory.py"], cwd=ROOT, check=True)


def check_exact_runs():
    pending = False
    for run_id, path in ((RUN, ".github/workflows/pgs-build.yml"), (CI, ".github/workflows/ci.yml")):
        run = run_state(run_id, path)
        if run["status"] != "completed":
            pending = True
        else:
            require(run["conclusion"] == "success", "Exact run failed: " + str(run_id))
    return not pending

def check_receipt_artifact(folder):
    receipt_dir = folder / "run-receipts"
    receipt_dir.mkdir()
    subprocess.run(["gh", "run", "download", str(RUN), "--repo", REPO,
                    "--name", "PGS-v0.0.19-validation-receipts", "--dir", str(receipt_dir)],
                   check=True, timeout=120)
    for name in ("PGS.json", "build-info.json"):
        require((receipt_dir / name).read_bytes() == (folder / name).read_bytes(),
                "Retained receipt differs from exact signed-build artifact")
    require((receipt_dir / "SHA256SUMS.txt").read_text().split() ==
            [EXPECTED[APK][2][7:], "PGS.apk"], "Signed-build checksum mismatch")

def main():
    global RELEASE_ID, EXPECTED
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check-only", action="store_true")
    args = parser.parse_args()
    require(os.environ.get("GITHUB_REPOSITORY") == REPO, "Unexpected repository")
    require(os.environ.get("GITHUB_REF") == "refs/heads/main", "Publication requires main")
    require(git("merge-base", SOURCE, "HEAD") == SOURCE, "Candidate source absent")
    if read("pgs/VERSION").strip() == "0.0.18":
        changed = set(git("diff", "--name-only", SOURCE, "HEAD").splitlines())
        require(changed <= {".github/workflows/pgs-v019-updater-acceptance.yml",
                            "tools/pgs_v019_updater_publish.py", "docs/PGS_REMAINING_REFERENCES.json"},
                "Unbuilt source changes on main")
    if not check_exact_runs():
        print("Exact build or CI is not complete; no release mutation. The completion event re-enters this gate.")
        return
    previous = gh(f"repos/{REPO}/releases/{PREVIOUS_ID}")
    require(previous["draft"] is False and previous["tag_name"] == "v0.0.18"
            and retained_asset_identity(previous) == PREVIOUS,
            "Previous public candidate changed")
    rows = gh("--paginate", "--slurp", f"repos/{REPO}/releases?per_page=100")
    matches = [row for page in rows for row in page if row["tag_name"] == TAG]
    require(len(matches) == 1, "Expected exactly one candidate")
    row = matches[0]
    RELEASE_ID = row["id"]
    EXPECTED = retained_asset_identity(row)
    require(type(RELEASE_ID) is int and RELEASE_ID > 0 and RELEASE_ID != PREVIOUS_ID
            and row["target_commitish"] == SOURCE and type(row["draft"]) is bool
            and row["prerelease"] is False
            and set(EXPECTED) == {APK, "PGS-Root.apk", "PGS-Root-module.zip", "PGS.json",
                                  "build-info.json", "root-build-info.json", "SHA256SUMS.txt"}
            and EXPECTED[APK][2] != "sha256:" + PREVIOUS_SHA, "Exact candidate mismatch")
    latest = gh(f"repos/{REPO}/releases/latest")
    require(latest["id"] == (PREVIOUS_ID if row["draft"] else RELEASE_ID), "Unexpected latest release")
    with tempfile.TemporaryDirectory() as tmp:
        folder = Path(tmp)
        assets, hashes = verify_assets(row, folder)
        check_receipt_artifact(folder)
        if read("pgs/VERSION").strip() == "0.0.19":
            require(row["draft"] is False and read("pgs/PGS_LAST_VERSION_CODE").strip() == str(CODE)
                    and json.loads(read("build-request.json")) == {"schema": 1, "enabled": False},
                    "Published ledger mismatch")
            print("Exact published ledger already verified.")
            return
        require(read("pgs/VERSION").strip() == "0.0.18"
                and read("pgs/PGS_LAST_VERSION_CODE").strip() == "2026111625"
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
                        "-f", "name=PGS v0.0.19 - homologação", "-F", "body=@" + str(notes))
            require(result["draft"] is False and retained_asset_identity(result) == EXPECTED, "Release response mismatch")
        latest = gh(f"repos/{REPO}/releases/latest")
        require(latest["id"] == RELEASE_ID and latest["tag_name"] == TAG
                and latest["draft"] is False and latest["prerelease"] is False
                and retained_asset_identity(latest) == EXPECTED and all(
                    a["browser_download_url"] == f"https://github.com/{REPO}/releases/download/{TAG}/{a['name']}"
                    for a in latest["assets"]), "Updater latest release mismatch")
        git("config", "user.name", "github-actions[bot]")
        git("config", "user.email", "41898282+github-actions[bot]@users.noreply.github.com")
        git("commit", "-m", "Record exact v0.0.19 updater acceptance candidate")
        git("push", "origin", "HEAD:refs/heads/main")
        if os.environ.get("GITHUB_OUTPUT"):
            with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf-8") as output:
                output.write("published=true\n")
        print("Exact candidate published; physical acceptance remains pending.")


if __name__ == "__main__":
    main()
