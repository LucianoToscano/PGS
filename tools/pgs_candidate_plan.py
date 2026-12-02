"""Prepare a local review copy of the next signed Android build request."""
import base64
import json
import os
import shutil

from game_update import SCHEMA, current_profile
from pgs_build_request import REPOSITORY, ROOT, TAG, parse_request
from pgs_candidate_draft import (
    parse_json, releases, require_previous_candidate, require_unused_target, run_gh,
)


def plan():
    cli = shutil.which("gh")
    if not cli:
        raise ValueError("GitHub CLI não encontrado.")
    env = {**os.environ, "GH_PROMPT_DISABLED": "1"}
    endpoint = f"repos/{REPOSITORY}"
    sha = parse_json(run_gh(cli, env, ["api", f"{endpoint}/branches/main"]))["commit"]["sha"]

    def fetch(path):
        response = parse_json(run_gh(cli, env, ["api", f"{endpoint}/contents/{path}?ref={sha}"]))
        if response.get("encoding") != "base64":
            raise ValueError("O GitHub retornou um formato inesperado.")
        return base64.b64decode(response["content"])

    profile = current_profile()
    profile_path = (SCHEMA / (profile["game_version"] + ".json")).relative_to(ROOT).as_posix()
    for path in ("pgs/VERSION", "pgs/PGS_LAST_VERSION_CODE", "pgs/native/schema/game/current.json", profile_path):
        if fetch(path).decode("utf-8").replace("\r\n", "\n") != (ROOT / path).read_text(encoding="utf-8"):
            raise ValueError("Atualize este checkout para usar o perfil e o registro de versões da main.")

    if json.loads(fetch("build-request.json")) != {"schema": 1, "enabled": False}:
        raise ValueError("A main já contém um pedido. Acompanhe o workflow antes de preparar outro.")
    previous = (ROOT / "pgs/VERSION").read_text(encoding="utf-8").strip()
    previous_tag = previous if previous.startswith("v") else f"v{previous}"
    match = TAG.fullmatch(previous_tag)
    if not match:
        raise ValueError("O registro de versões contém uma versão inválida.")
    major, minor, patch = map(int, match.groups())
    code = int((ROOT / "pgs/PGS_LAST_VERSION_CODE").read_text(encoding="utf-8").strip())
    tag = f"v{major}.{minor}.{patch + 1}"
    rows = releases(cli, env)
    previous_release = next((row for row in rows if row.get("tag_name") == previous_tag and not row.get("draft")), None)
    if previous_release is None:
        raise ValueError("Release anterior publicado não encontrado.")
    apk = next((asset for asset in previous_release["assets"] if asset.get("name") == f"PGS.{previous_tag}.apk"), None)
    if apk is None:
        raise ValueError("APK anterior não encontrado no release publicado.")
    payload = {
        "schema": 1, "enabled": True, "version": tag,
        "previous_version_code": code, "previous_apk_sha256": (apk.get("digest") or "").removeprefix("sha256:"),
        "game_version": profile["game_version"], "game_version_code": profile["version_code"],
        "input_sha256": profile["input_sha256"], "authorized_input": True,
        "retain_authorized_candidate": True,
    }
    request = parse_request(payload, previous, code, profile)
    require_previous_candidate(cli, env, request)
    require_unused_target(cli, env, request)
    payload.update(enabled=False, authorized_input=False)
    folder = ROOT / ".local"
    folder.mkdir(exist_ok=True)
    target = folder / f"build-request.{tag}.review.json"
    content = json.dumps(payload, indent=2) + "\n"
    try:
        with target.open("x", encoding="utf-8", newline="\n") as output:
            output.write(content)
    except FileExistsError:
        if target.read_text(encoding="utf-8") != content:
            raise ValueError(f"O pedido local já foi editado. Confira {target}.") from None
    print(f"Pedido para revisão: {target}")
    print(f"Versão proposta: {tag}. Código Android esperado: {request.expected_code}.")
    print("O pedido local está desativado e precisa de autorização antes de entrar na main.")


if __name__ == "__main__":
    try:
        plan()
    except (ValueError, OSError, KeyError, TypeError) as error:
        raise SystemExit(str(error)) from None
