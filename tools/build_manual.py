#!/usr/bin/env python3
"""Generate the single PGS manual from canonical sections.

Source: ``docs/manual/pt/*.md`` (canonical, PT-BR) and
``docs/manual/en/*.md`` (same structure and numbering, EN).
Output: ``docs/PGS-MANUAL.md`` and ``docs/PGS-MANUAL.en.md``.

Version facts are NEVER written by hand in a section. They are injected
here from the only sources of truth:

- public version: ``pgs/VERSION`` (e.g. ``0.0.19``)
- internal candidate: ``build-request.json`` (e.g. ``0.0.23``)
- base game: ``build-request.json`` ``game_version`` /
  ``game_version_code`` (e.g. ``0.439.0`` / ``2026111602``)
- public versionCode: ``build-request.json`` ``previous_version_code``
  (the code of the published public release)
- signing certificate / public APK SHA-256: from the published baseline
  recorded in ``docs/en/BUILDING.md`` at generation time — the generator
  does NOT invent them; if the baseline table cannot be found, generation
  fails instead of writing a wrong hash. Pass them explicitly with
  ``--signing-cert`` / ``--public-apk-sha256`` when generating from a
  checkout where the baseline table moved.

Placeholders replaced in sections (both languages):

    {{PGS_PUBLIC_VERSION}}    e.g. 0.0.19
    {{PGS_INTERNAL_VERSION}}  e.g. 0.0.23
    {{GAME_VERSION}}          e.g. 0.439.0
    {{GAME_VERSION_CODE}}     e.g. 2026111602
    {{PUBLIC_VERSION_CODE}}   e.g. 2026111626
    {{SIGNING_CERT_SHA256}}   e.g. D9:5C:6B:...
    {{PUBLIC_APK_SHA256}}     e.g. d75f851d...
    {{GENERATED_DATE}}        UTC date, YYYY-MM-DD

Nobody edits the generated files by hand: edit a section in
``docs/manual/`` and regenerate. ``tools/check_manual.py`` verifies the
generated files are up to date.

Usage:
    python3 tools/build_manual.py [--root REPO_ROOT]
                                  [--manual-dir DIR] [--out-dir DIR]
                                  [--signing-cert CERT]
                                  [--public-apk-sha256 SHA]

Exit code 0 on success; 1 on any error (missing section, missing
version source, unresolved placeholder, parity mismatch).
"""

from __future__ import annotations

import argparse
import json
import re
import sys
from datetime import datetime, timezone
from pathlib import Path

# Canonical order: filename stem -> (number, title PT, title EN).
# Titles are only used for the table of contents; the section files
# carry their own headings.
SECTIONS = [
    ("00-capa", "0", "Capa e fonte única de verdade", "Cover and single source of truth"),
    ("01-o-que-e", "1", "O que é o PGS", "What PGS is"),
    ("02-instalar-atualizar", "2", "Instalar e atualizar", "Install and update"),
    ("03-versoes-releases", "3", "Versões e releases", "Versions and releases"),
    ("04-politica-atualizacao-assinatura", "4", "Política de atualização e assinatura", "Update and signing policy"),
    ("05-arquitetura", "5", "Arquitetura", "Architecture"),
    ("06-build", "6", "Build", "Build"),
    ("07-jogo-base", "7", "Jogo-base", "Base game"),
    ("08-funcionalidades", "8", "Funcionalidades", "Features"),
    ("09-root-zygisk", "9", "Root e Zygisk", "Root and Zygisk"),
    ("10-idiomas", "10", "Idiomas e traduções", "Languages and translations"),
    ("11-upstream", "11", "Upstream (PGRazor)", "Upstream (PGRazor)"),
    ("12-riscos-seguranca-legal", "12", "Riscos, segurança e legal", "Risks, security and legal"),
    ("13-contribuir-governanca", "13", "Contribuir e governança", "Contribute and governance"),
    ("14-manutencao", "14", "Manutenção", "Maintenance"),
    ("apendice-a-historico-releases", "A", "Apêndice A — Histórico de releases", "Appendix A — Release history"),
    ("apendice-b-comunidade-forks", "B", "Apêndice B — Comunidade e forks", "Appendix B — Community and forks"),
    ("apendice-c-diario-migracao-nativa", "C", "Apêndice C — Diário de migração nativa", "Appendix C — Native migration diary"),
    ("apendice-d-ferramentas-backends", "D", "Apêndice D — Ferramentas e backends", "Appendix D — Tools and backends"),
]

PLACEHOLDER_RE = re.compile(r"\{\{[A-Z_]+\}\}")


def fail(message: str) -> "SystemExit":
    raise SystemExit(f"build_manual: error: {message}")


def read_version_sources(root: Path) -> dict[str, str]:
    """Read the single sources of truth. Nothing here is invented."""
    version_path = root / "pgs" / "VERSION"
    try:
        public = version_path.read_text(encoding="utf-8").strip()
    except OSError:
        fail(f"cannot read public version source {version_path}")
    if not re.fullmatch(r"\d+\.\d+\.\d+", public):
        fail(f"{version_path} must contain a single X.Y.Z version, got {public!r}")

    request_path = root / "build-request.json"
    try:
        data = json.loads(request_path.read_text(encoding="utf-8"))
    except OSError:
        fail(f"cannot read internal candidate source {request_path}")
    except json.JSONDecodeError as exc:
        fail(f"{request_path} is not valid JSON: {exc}")

    internal = str(data.get("version", "")).lstrip("v")
    game = str(data.get("game_version", ""))
    game_code = str(data.get("game_version_code", ""))
    public_code = str(data.get("previous_version_code", ""))
    if not re.fullmatch(r"\d+\.\d+\.\d+", internal):
        fail(f"{request_path} has no usable internal version: {internal!r}")
    if not re.fullmatch(r"\d+\.\d+\.\d+", game):
        fail(f"{request_path} has no usable game_version: {game!r}")
    return {
        "PGS_PUBLIC_VERSION": public,
        "PGS_INTERNAL_VERSION": internal,
        "GAME_VERSION": game,
        "GAME_VERSION_CODE": game_code,
        "PUBLIC_VERSION_CODE": public_code,
    }


def read_baseline_hashes(root: Path, cert_arg: str | None, apk_arg: str | None) -> dict[str, str]:
    """Signing certificate and public APK SHA-256.

    Read from the published-baseline table in docs/en/BUILDING.md when
    present; explicit CLI arguments override it. Fail rather than guess.
    """
    cert = cert_arg or ""
    apk = apk_arg or ""
    if not cert or not apk:
        baseline = root / "docs" / "en" / "BUILDING.md"
        try:
            text = baseline.read_text(encoding="utf-8")
        except OSError:
            text = ""
        if not cert:
            m = re.search(r"Signing certificate SHA-256[^`]*`([0-9A-F:]{95})`", text)
            cert = m.group(1) if m else ""
        if not apk:
            m = re.search(r"APK SHA-256[^`]*`([0-9a-f]{64})`", text)
            apk = m.group(1) if m else ""
    if not cert:
        fail("signing certificate SHA-256 not found: pass --signing-cert")
    if not apk:
        fail("public APK SHA-256 not found: pass --public-apk-sha256")
    return {"SIGNING_CERT_SHA256": cert, "PUBLIC_APK_SHA256": apk}


def strip_section_header(text: str) -> str:
    """Drop the per-section metadata header block.

    Sections start with a title line, then a bullet block with
    Owner / Última revisão / Fonte(s) / Estado / Versão de referência,
    then the real content (which starts at its own H1). The bullet
    block is metadata for the canonical source file, not manual
    content, so it is removed from the generated output.
    """
    lines = text.splitlines()
    out: list[str] = []
    seen_content_heading = False
    for line in lines:
        if not seen_content_heading:
            if line.startswith("# ") and out:
                # First H1 after the section title = content start.
                seen_content_heading = True
                out.append(line)
                continue
            if re.match(r"^- \*\*(Owner|Última revisão|Last reviewed|Fonte|Source|Estado|Status|Versão pública|Public reference)", line):
                continue
            if line.strip() == "" and not out:
                continue
            out.append(line)
            continue
        out.append(line)
    return "\n".join(out).strip() + "\n"


def build_one(lang: str, manual_dir: Path, values: dict[str, str]) -> str:
    lang_dir = manual_dir / lang
    if not lang_dir.is_dir():
        fail(f"missing section directory {lang_dir}")
    parts: list[str] = []
    title = "Manual do PGS" if lang == "pt" else "PGS Manual"
    lang_name = "PT-BR (canônico)" if lang == "pt" else "EN"
    header = (
        f"# {title}\n\n"
        f"> **Documento gerado — não edite à mão.**\n"
        f"> Fonte canônica: `docs/manual/{lang}/` (uma seção por arquivo).\n"
        f"> Edite a seção e rode `python3 tools/build_manual.py` para regenerar.\n"
        f"> Idioma: {lang_name}. Versão pública: v{values['PGS_PUBLIC_VERSION']} · "
        f"interna (não é release público): v{values['PGS_INTERNAL_VERSION']} · "
        f"jogo-base: {values['GAME_VERSION']}.\n"
        f"> Gerado em {values['GENERATED_DATE']}.\n\n"
        f"## Sumário\n\n"
    )
    for stem, number, title_pt, title_en in SECTIONS:
        t = title_pt if lang == "pt" else title_en
        # Plain list, no anchors: section headings are written by
        # their authors in PT/EN wording, so generated anchors would
        # be guesswork and would break silently.
        header += f"- {number}. {t}\n"
    header += "\n---\n\n"
    parts.append(header)

    for stem, number, title_pt, title_en in SECTIONS:
        path = lang_dir / f"{stem}.md"
        if not path.is_file():
            fail(f"missing section file {path}")
        text = path.read_text(encoding="utf-8")
        text = strip_section_header(text)
        for key, value in values.items():
            text = text.replace("{{" + key + "}}", value)
        leftover = PLACEHOLDER_RE.findall(text)
        if leftover:
            fail(f"{path} has unresolved placeholders: {sorted(set(leftover))}")
        parts.append(text.rstrip() + "\n\n---\n\n")
    return "".join(parts)


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path(__file__).resolve().parent.parent,
                        help="repository root (default: parent of tools/)")
    parser.add_argument("--manual-dir", type=Path, default=None,
                        help="docs/manual directory (default: <root>/docs/manual)")
    parser.add_argument("--out-dir", type=Path, default=None,
                        help="output directory (default: <root>/docs)")
    parser.add_argument("--signing-cert", default=None)
    parser.add_argument("--public-apk-sha256", default=None)
    args = parser.parse_args(argv)

    root = args.root
    manual_dir = args.manual_dir or (root / "docs" / "manual")
    out_dir = args.out_dir or (root / "docs")
    values = read_version_sources(root)
    values.update(read_baseline_hashes(root, args.signing_cert, args.public_apk_sha256))
    values["GENERATED_DATE"] = datetime.now(timezone.utc).strftime("%Y-%m-%d")

    # Parity: same stems in pt and en.
    pt = {p.stem for p in (manual_dir / "pt").glob("*.md")} if (manual_dir / "pt").is_dir() else set()
    en = {p.stem for p in (manual_dir / "en").glob("*.md")} if (manual_dir / "en").is_dir() else set()
    expected = {stem for stem, _, _, _ in SECTIONS}
    if pt != expected:
        fail(f"pt sections mismatch: missing={sorted(expected - pt)} extra={sorted(pt - expected)}")
    if en != expected:
        fail(f"en sections mismatch: missing={sorted(expected - en)} extra={sorted(en - expected)}")

    out_dir.mkdir(parents=True, exist_ok=True)
    for lang, name in (("pt", "PGS-MANUAL.md"), ("en", "PGS-MANUAL.en.md")):
        text = build_one(lang, manual_dir, values)
        (out_dir / name).write_text(text, encoding="utf-8")
        lines = text.count("\n")
        print(f"wrote {out_dir / name} ({lines} lines, {len(text)} bytes)")
    print(
        f"public=v{values['PGS_PUBLIC_VERSION']} "
        f"internal=v{values['PGS_INTERNAL_VERSION']} "
        f"game={values['GAME_VERSION']} (code {values['GAME_VERSION_CODE']})"
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
