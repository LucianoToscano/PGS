"""Submit or reuse a signed device-test APK from the canonical GitHub branch."""
import argparse
import base64
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import time

from pgs_build_request import REPOSITORY, REQUEST_PATH, ROOT, SHA256, TAG, parse_request
from pgs_candidate_draft import (
    ROOT_NAMES, SIGNER, check_build_target, digest, parse_json, releases,
    retained_asset_identity, run_gh,
)

BRANCH = "main"
DISABLED = {"schema": 1, "enabled": False}
WORKFLOW = "pgs-build.yml"


class GitHub:
    def __init__(self):
        self.cli = shutil.which("gh")
        if not self.cli:
            raise ValueError("GitHub CLI não encontrado.")
        self.env = {**os.environ, "GH_PROMPT_DISABLED": "1"}

    def run(self, args):
        return run_gh(self.cli, self.env, args)

    def api(self, path):
        return parse_json(self.run(["api", f"repos/{REPOSITORY}/{path}"]))

    def file(self, path, commit):
        data = self.api(f"contents/{path}?ref={commit}")
        return base64.b64decode(data["content"]).decode("utf-8")

    def commit_request(self, head, payload, title):
        entry = base64.b64encode((json.dumps(payload, indent=2) + "\n").encode()).decode()
        operation = {
            "query": "mutation($input: CreateCommitOnBranchInput!) { createCommitOnBranch(input:$input) { commit { oid } } }",
            "variables": {"input": {
                "branch": {"repositoryNameWithOwner": REPOSITORY, "branchName": BRANCH},
                "expectedHeadOid": head, "message": {"headline": title},
                "fileChanges": {"additions": [{"path": REQUEST_PATH, "contents": entry}]},
            }},
        }
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "request.json"
            path.write_text(json.dumps(operation), encoding="utf-8")
            response = parse_json(self.run(["api", "graphql", "--input", str(path)]))
        return response["data"]["createCommitOnBranch"]["commit"]["oid"]


def matching_code(gh, old, current):
    if old == current:
        return True
    comparison = gh.api(f"compare/{old}...{current}")
    files = comparison.get("files")
    return (comparison.get("status") in ("ahead", "identical") and isinstance(files, list)
            and len(files) < 300 and all(file.get("filename") == REQUEST_PATH for file in files))


def verified_release(gh, row):
    tag = row["tag_name"]
    if not TAG.fullmatch(tag):
        raise ValueError("Versão do release inválida.")
    assets = retained_asset_identity(row)
    apk_name = f"PGS.{tag}.apk"
    asset = assets[apk_name]
    receipt = parse_json(gh.run(["api", "-H", "Accept: application/octet-stream",
                                f"repos/{REPOSITORY}/releases/assets/{assets['PGS.json'][0]}"]))
    if (receipt.get("pgs_version") != tag or receipt.get("release_asset") != apk_name
            or "sha256:" + receipt.get("sha256", "") != asset[2]
            or receipt.get("signing_certificate_sha256") != SIGNER
            or receipt.get("bytes") != asset[1] or type(receipt.get("version_code")) is not int):
        raise ValueError("Recibo e APK assinado divergem.")
    return receipt, assets


def deliver(gh, row, root, open_folder):
    receipt, assets = verified_release(gh, row)
    tag = row["tag_name"]
    names = (receipt["release_asset"], *ROOT_NAMES[:2]) if root else (receipt["release_asset"],)
    if root and not all(name in assets for name in ROOT_NAMES):
        raise ValueError("O rascunho tem o APK padrão. Abra Gerar APK de teste para concluir o pedido pendente e depois solicite Root novamente.")
    folder = ROOT / ".local" / "apks" / f'{tag}-{receipt["version_code"]}'
    folder.mkdir(parents=True, exist_ok=True)
    for name in names:
        path = folder / name
        expected = assets[name][2].removeprefix("sha256:")
        if not path.is_file() or digest(path) != expected:
            with tempfile.TemporaryDirectory(dir=folder) as download:
                subprocess.check_call([gh.cli, "release", "download", tag, "--repo", REPOSITORY,
                                       "--pattern", name, "--dir", download], env=gh.env, timeout=300)
                source = Path(download) / name
                if digest(source) != expected:
                    raise ValueError(f"SHA-256 inválido no arquivo {name}.")
                source.replace(path)
        print(path, flush=True)
    if open_folder and os.name == "nt":
        os.startfile(folder)


def watch(gh, sha, resume):
    deadline = time.monotonic() + 90
    while True:
        rows = gh.api(f"actions/workflows/{WORKFLOW}/runs?branch={BRANCH}&head_sha={sha}&event=push")["workflow_runs"]
        if rows:
            run = rows[0]
            print(run["html_url"], flush=True)
            run_id = str(run["id"])
            if resume and run["conclusion"] in ("failure", "cancelled", "timed_out"):
                gh.run(["run", "rerun", run_id, "--repo", REPOSITORY, "--failed"])
            try:
                subprocess.check_call([gh.cli, "run", "watch", run_id, "--repo", REPOSITORY,
                                       "--exit-status", "--interval", "15"], env=gh.env, timeout=5400)
            except subprocess.CalledProcessError:
                raise ValueError(f"O build falhou. Veja os detalhes em {run['html_url']}") from None
            return
        if time.monotonic() >= deadline:
            raise ValueError("A execução ainda não apareceu. Reabra o botão para acompanhar o mesmo pedido.")
        time.sleep(3)


def run(root, read_only, open_folder):
    gh = GitHub()
    head = gh.api(f"branches/{BRANCH}")["commit"]["sha"]
    prior = json.loads(gh.file(REQUEST_PATH, head))
    resume = prior != DISABLED
    if not resume:
        version = gh.file("pgs/VERSION", head).strip()
        previous_tag = "v" + version.removeprefix("v")
        major, minor, patch = map(int, TAG.fullmatch(previous_tag).groups())
        tag = f"v{major}.{minor}.{patch + 1}"
        rows = releases(gh.cli, gh.env)
        draft = next((row for row in rows if row.get("tag_name") == tag and row.get("draft")), None)
        if (draft and matching_code(gh, draft["target_commitish"], head)
                and (not root or set(ROOT_NAMES).issubset(retained_asset_identity(draft)))):
            print("Candidata assinada encontrada. Reaproveitando o APK.", flush=True)
            deliver(gh, draft, root, open_folder)
            return
        if read_only:
            raise ValueError(f"Há código novo ou pacote faltando. A próxima candidata é {tag}.")
        optional_root = "steps.request.outputs.build_root" in gh.file(f".github/workflows/{WORKFLOW}", head)
        old_release = next(row for row in rows if row.get("tag_name") == previous_tag and not row.get("draft"))
        receipt, _ = verified_release(gh, old_release)
        code = int(gh.file("pgs/PGS_LAST_VERSION_CODE", head).strip())
        folder = "pgs/native/schema/game"
        profile_name = json.loads(gh.file(f"{folder}/current.json", head))["profile"]
        if not re.fullmatch(r"[0-9.]+\.json", profile_name):
            raise ValueError("Perfil Android inválido.")
        profile = json.loads(gh.file(f"{folder}/{profile_name}", head))
        if not SHA256.fullmatch(profile["input_sha256"]):
            raise ValueError("SHA-256 da entrada original inválido.")
        payload = {
            "schema": 1, "enabled": True, "version": tag,
            "previous_version_code": code, "previous_apk_sha256": receipt["sha256"],
            "game_version": profile["game_version"], "game_version_code": profile["version_code"],
            "input_sha256": profile["input_sha256"], "authorized_input": True,
            "retain_authorized_candidate": True,
        }
        if optional_root:
            payload["build_root"] = root
        elif not root:
            print("O GitHub ainda usa o fluxo que também compila Root. Você receberá o APK padrão.", flush=True)
        if draft:
            old_receipt, _ = verified_release(gh, draft)
            payload["supersede_draft"] = {"release_id": draft["id"], "source": draft["target_commitish"],
                                          "sha256": old_receipt["sha256"], "version_code": old_receipt["version_code"]}
        request = parse_request(payload, version, code, profile)
        check_build_target(gh.cli, gh.env, request)
        sha = gh.commit_request(head, payload, f"Request signed device-test candidate {tag}")
        print(f"Build iniciado para {tag}, código Android {request.expected_code}.", flush=True)
    else:
        if read_only:
            raise ValueError("Já existe um pedido ativo. Abra a ação de build para acompanhar.")
        payload = prior
        tag = payload["version"]
        if root and not payload.get("build_root", True):
            raise ValueError("Há um build sem Root em andamento. Aguarde antes de solicitar Root.")
        history = gh.api(f"commits?sha={head}&path={REQUEST_PATH}&per_page=1")
        sha = history[0]["sha"]
        if json.loads(gh.file(REQUEST_PATH, sha)) != prior:
            raise ValueError("O commit do pedido ativo não pôde ser confirmado.")
        print(f"Acompanhando o pedido existente de {tag}.", flush=True)
    def current_draft():
        return next((row for row in releases(gh.cli, gh.env)
                     if row.get("tag_name") == tag and row.get("draft") and row.get("target_commitish") == sha), None)

    result = current_draft() if resume else None
    if result is None:
        watch(gh, sha, resume)
        result = current_draft()
    if result is None:
        raise ValueError("O GitHub concluiu o build sem retornar o rascunho esperado.")
    deliver(gh, result, root, open_folder)
    latest = gh.api(f"branches/{BRANCH}")["commit"]["sha"]
    if matching_code(gh, sha, latest):
        print("Candidata assinada pronta para teste. O release segue em rascunho.", flush=True)
    else:
        print("Entraram mudanças na main durante o build. Rode de novo para compilar a revisão mais recente.", flush=True)
    if json.loads(gh.file(REQUEST_PATH, latest)) == payload:
        gh.commit_request(latest, DISABLED, f"Close completed signed build request for {tag}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", action="store_true")
    parser.add_argument("--read-only", action="store_true")
    parser.add_argument("--open-folder", action="store_true")
    args = parser.parse_args()
    try:
        run(args.root, args.read_only, args.open_folder)
    except (AttributeError, IndexError, KeyError, OSError, StopIteration, TypeError, ValueError,
            subprocess.SubprocessError) as error:
        raise SystemExit(str(error) or "O GitHub não retornou a candidata esperada.") from None
