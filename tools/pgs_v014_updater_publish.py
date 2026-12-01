"""Publish only the exact owner-authorized v0.0.14 updater acceptance candidate.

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
SOURCE = "f5af2c816f69224cd485d9fccf2833acc8c602e5"
RUN = 46628146550
CI = 46628146497
TAG = "v0.0.14"
CODE = 2026111621
APK = "PGS.v0.0.14.apk"
RELEASE_ID = 0
PREVIOUS_ID = 464575748
PREVIOUS_SHA = "4bebe190244375defcb815e43a4ff32b7838bf4bda311c9d9da789b80d3013f3"
ROOT = Path(__file__).resolve().parents[1]
PREVIOUS = {
    "build-info.json": (816816073, 460, "sha256:64779dd38995e632c71175de641f24badd479f5c15f29eec1e98c62658158802"),
    "PGS-Root-module.zip": (816816174, 7502251, "sha256:3e66dff0b04b74e974847bc309ca4bfdbfce7b24ce7ba2aaa1b1003308566ad5"),
    "PGS-Root.apk": (816816071, 7529086, "sha256:18d9b3038ab290334c532be54314cd367977244d87c8cf386640987cedfec8a1"),
    "PGS.json": (816816081, 727, "sha256:b4673b087362e627bfe0b53148a5eef585f7ed67427fb3985656b94822056631"),
    "PGS.v0.0.13.apk": (816816083, 187225110, "sha256:4bebe190244375defcb815e43a4ff32b7838bf4bda311c9d9da789b80d3013f3"),
    "root-build-info.json": (816816191, 682, "sha256:f989ef126e08ca657c03811ef22cfd5978abe75ff9ae264e8fc776bf0bdb035a"),
    "SHA256SUMS.txt": (816816082, 247, "sha256:445de8e8e1406c7758b383770bfd0b74999f4df305fd2cc1962f277470b495ec"),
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
    expected = {"pgs_version": TAG, "version_code": CODE, "previous_version_code": 2026111620,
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
            "Quest Preview: resolve the original visible question-mark image within the same reward cell, including both native image fields; preserve the grass and reference label layout (PR #139).",
            "Technical preview status under the independent switch. An exact existing encounter can supply species and verified IVs; hidden pre-claim data remains unknown.",
            "Joystick: restore proportions and contrast of the supplied artwork, translucent base and double white grip. Preserve existing scale and motion engine.",
            "Directional lock: monotonic center-hold deadline, final touch direction, jitter and cancellation handling. Includes regressions for delayed touch callbacks.",
            "Signed candidate for physical acceptance. Actual card rendering, undisclosed rewards, and joystick behavior on the device remain to be verified.",
        ],
        True: [
            "Prévia das missões: identificação da imagem original visível da interrogação na própria recompensa, incluindo os dois campos nativos de imagem; preservação do mato e disposição de referência (PR #139).",
            "Diagnóstico técnico abaixo do interruptor independente. Encontro existente e inequivocamente correspondente pode fornecer espécie e IVs comprovados; dados ocultos antes do resgate permanecem desconhecidos.",
            "Joystick: proporções e contraste corrigidos usando a arte já importada, base translúcida e alça dupla branca. Escala e motor de movimento preservados.",
            "Bloqueio direcional: prazo monotônico do toque longo no centro, direção da soltura, tolerância e cancelamento. Testes de callback atrasado incluídos.",
            "Candidata assinada para homologação física. Renderização real, recompensas ocultas e comportamento do joystick no aparelho ainda a verificar.",
        ],
    }
    for pt, path in ((False, "docs/releases/v0.0.14.md"), (True, "docs/pt-BR/releases/v0.0.14.md")):
        require(not (ROOT / path).exists(), "Unexpected existing release notes: " + path)
        note = "# PGS v0.0.14\n\n"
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
        note += f"- Previous public release v0.0.13, ID {PREVIOUS_ID}; SHA-256 {PREVIOUS_SHA}.\n"
        write(path, note)
    write("pgs/VERSION", "0.0.14\n")
    write("pgs/PGS_LAST_VERSION_CODE", str(CODE) + "\n")
    write("build-request.json", '{"schema": 1, "enabled": false}\n')
    for path in ("website/src/content.en.js", "website/src/content.pt-BR.js"):
        content = read(path).replace("v0.0.13", TAG)
        content = content.replace("The non-root in-app update was confirmed by the owner; separate Root device testing remains unverified.",
                                  "Owner-authorized updater testing is available; physical acceptance remains pending.")
        content = content.replace("O respons\u00e1vel confirmou a atualiza\u00e7\u00e3o interna sem Root; testes Root em aparelho permanecem n\u00e3o verificados.",
                                  "Teste pelo atualizador autorizado pelo respons\u00e1vel; homologa\u00e7\u00e3o f\u00edsica pendente.")
        write(path, content)
    for path in ("docs/BUILDING.md", "docs/en/BUILDING.md", "docs/pt-BR/BUILDING.md"):
        content = read(path)
        # These files contain only the current baseline; the release notes and history are untouched.
        import re
        substitutions = {"v0.0.13": TAG, "2026111620": str(CODE),
                         "2026111621": str(CODE + 1), PREVIOUS_SHA: hashes[APK]}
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
    old_row = "| **v0.0.13** | Pok\u00e9mon GO 0.439.0 | **2026111620** |"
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
        "website/src/content.en.js", "website/src/content.pt-BR.js", "docs/releases/v0.0.14.md",
        "docs/pt-BR/releases/v0.0.14.md", "docs/BUILDING.md", "docs/en/BUILDING.md",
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
                    "--name", "PGS-v0.0.14-validation-receipts", "--dir", str(receipt_dir)],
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
    if read("pgs/VERSION").strip() == "0.0.13":
        changed = set(git("diff", "--name-only", SOURCE, "HEAD").splitlines())
        require(changed <= {".github/workflows/pgs-v014-updater-acceptance.yml",
                            "tools/pgs_v014_updater_publish.py", "docs/PGS_REMAINING_REFERENCES.json"},
                "Unbuilt source changes on main")
    if not check_exact_runs():
        print("Exact build or CI is not complete; no release mutation. The completion event re-enters this gate.")
        return
    previous = gh(f"repos/{REPO}/releases/{PREVIOUS_ID}")
    require(previous["draft"] is False and previous["tag_name"] == "v0.0.13"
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
        if read("pgs/VERSION").strip() == "0.0.14":
            require(row["draft"] is False and read("pgs/PGS_LAST_VERSION_CODE").strip() == str(CODE)
                    and json.loads(read("build-request.json")) == {"schema": 1, "enabled": False},
                    "Published ledger mismatch")
            print("Exact published ledger already verified.")
            return
        require(read("pgs/VERSION").strip() == "0.0.13"
                and read("pgs/PGS_LAST_VERSION_CODE").strip() == "2026111620"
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
                        "-f", "name=PGS v0.0.14 - homologação", "-F", "body=@" + str(notes))
            require(result["draft"] is False and retained_asset_identity(result) == EXPECTED, "Release response mismatch")
        latest = gh(f"repos/{REPO}/releases/latest")
        require(latest["id"] == RELEASE_ID and latest["tag_name"] == TAG
                and latest["draft"] is False and latest["prerelease"] is False
                and retained_asset_identity(latest) == EXPECTED and all(
                    a["browser_download_url"] == f"https://github.com/{REPO}/releases/download/{TAG}/{a['name']}"
                    for a in latest["assets"]), "Updater latest release mismatch")
        git("config", "user.name", "github-actions[bot]")
        git("config", "user.email", "41898282+github-actions[bot]@users.noreply.github.com")
        git("commit", "-m", "Record exact v0.0.14 updater acceptance candidate")
        git("push", "origin", "HEAD:refs/heads/main")
        if os.environ.get("GITHUB_OUTPUT"):
            with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf-8") as output:
                output.write("published=true\n")
        print("Exact candidate published; physical acceptance remains pending.")


if __name__ == "__main__":
    main()
