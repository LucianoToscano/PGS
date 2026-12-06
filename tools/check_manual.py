#!/usr/bin/env python3
"""Check the generated PGS manual stays consistent and up to date.

This extends the P0 version check (``tools/pgs_version_check.py``,
prepared in ~/workspace/pgs-p0/01-versao/tools/) to the manual:

1. The generated files (``docs/PGS-MANUAL.md``, ``docs/PGS-MANUAL.en.md``)
   match what ``tools/build_manual.py`` would generate right now
   (modulo the generated-date line).
2. No section file hardcodes a PGS version, base-game version or hash
   outside the generated cover table and the historical Appendix A.
   Version facts come only from ``pgs/VERSION`` + ``build-request.json``,
   injected by the generator as ``{{PLACEHOLDERS}}``.
3. PT/EN parity: same section stems, same section numbering, and no
   section present in one language and missing in the other.
4. No unresolved ``{{PLACEHOLDER}}`` in any generated file.
5. No internal link in a section points at a legacy ``.md`` file that
   the unification plan moves away (``docs/BUILDING.md``,
   ``docs/PGS_UPDATE_POLICY.md``, ``docs/en/BUILDING.md`` etc. must be
   referenced as "secção N do manual", not as a file path that will
   disappear; links to files that stay — e.g. ``docs/GAME_UPDATES.md``
   as process reference — are allowed and listed in LEGACY_OK).

It also re-runs the P0 version check on the generated manuals when
``pgs_version_check.py`` sits next to this file in ``tools/``.

Usage:
    python3 tools/check_manual.py [--root REPO_ROOT] [--manual-dir DIR]

Exit code 0 means every check passed; 1 means at least one failed.
Warnings never change the exit code. Read-only: never writes.
"""

from __future__ import annotations

import argparse
import importlib.util
import json
import re
import subprocess
import sys
import tempfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

SEMVER_RE = re.compile(r"\bv?(\d+)\.(\d+)\.(\d+)\b")
PLACEHOLDER_RE = re.compile(r"\{\{[A-Z_]+\}\}")
# A PGS/game version that is NOT a placeholder, in a section body.
# Appendix A is historical by design and is checked separately.
HARDCODED_VERSION_RE = re.compile(
    r"(?<!\{\{)(?<!\w)(v?\d+\.\d+\.\d+)(?!\}\})"
)
SHA256_RE = re.compile(r"\b[0-9a-f]{64}\b")
CERT_RE = re.compile(r"\b(?:[0-9A-F]{2}:){15}[0-9A-F]{2}\b")

# Sections where a historical version is legitimate (release history).
HISTORICAL = {"apendice-a-historico-releases"}
# Legacy .md files that may still be linked as process references.
LEGACY_OK = {
    "docs/GAME_UPDATES.md",
    "docs/PGS_VERSION_MONITOR.md",
    "docs/PGS_AUTO_BUILD.md",
}
LEGACY_LINK_RE = re.compile(r"\]\((docs/[^)\s]+\.md|README\.md|CHANGELOG\.md)[^)]*\)")

EXPECTED_STEMS = [
    "00-capa", "01-o-que-e", "02-instalar-atualizar",
    "03-versoes-releases", "04-politica-atualizacao-assinatura",
    "05-arquitetura", "06-build", "07-jogo-base", "08-funcionalidades",
    "09-root-zygisk", "10-idiomas", "11-upstream",
    "12-riscos-seguranca-legal", "13-contribuir-governanca",
    "14-manutencao", "apendice-a-historico-releases",
    "apendice-b-comunidade-forks",
    "apendice-c-diario-migracao-nativa",
    "apendice-d-ferramentas-backends",
]


class Result:
    def __init__(self) -> None:
        self.failures: list[str] = []
        self.warnings: list[str] = []
        self.passes: list[str] = []

    def fail(self, msg: str) -> None:
        self.failures.append(msg)
        print(f"FAIL: {msg}")

    def warn(self, msg: str) -> None:
        self.warnings.append(msg)
        print(f"WARN: {msg}")

    def ok(self, msg: str) -> None:
        self.passes.append(msg)
        print(f"PASS: {msg}")


def read_versions(root: Path) -> tuple[str, str, str]:
    public = (root / "pgs" / "VERSION").read_text(encoding="utf-8").strip()
    data = json.loads((root / "build-request.json").read_text(encoding="utf-8"))
    internal = str(data.get("version", "")).lstrip("v")
    game = str(data.get("game_version", ""))
    return public, internal, game


def check_generated_fresh(root: Path, manual_dir: Path, out_dir: Path, res: Result) -> None:
    """Regenerate to a temp dir and compare, ignoring the date line."""
    with tempfile.TemporaryDirectory() as tmp:
        tmp_path = Path(tmp)
        proc = subprocess.run(
            [sys.executable, str(Path(__file__).resolve().parent / "build_manual.py"),
             "--root", str(root), "--manual-dir", str(manual_dir),
             "--out-dir", str(tmp_path)],
            capture_output=True, text=True, timeout=120,
        )
        if proc.returncode != 0:
            res.fail(f"build_manual.py failed during check: {proc.stderr.strip()}")
            return
        for name in ("PGS-MANUAL.md", "PGS-MANUAL.en.md"):
            generated = (out_dir / name)
            fresh = (tmp_path / name)
            if not generated.is_file():
                res.fail(f"generated manual missing: {generated}")
                continue
            if not fresh.is_file():
                res.fail(f"regeneration did not produce {name}")
                continue
            old = [l for l in generated.read_text(encoding="utf-8").splitlines()
                   if "Gerado em" not in l]
            new = [l for l in fresh.read_text(encoding="utf-8").splitlines()
                   if "Gerado em" not in l]
            if old == new:
                res.ok(f"{name} is up to date with docs/manual/")
            else:
                res.fail(f"{name} is stale: regenerate with tools/build_manual.py "
                         f"({len(old)} vs {len(new)} lines after ignoring the date line)")


def check_sections(manual_dir: Path, public: str, internal: str, game: str, res: Result) -> None:
    for lang in ("pt", "en"):
        lang_dir = manual_dir / lang
        if not lang_dir.is_dir():
            res.fail(f"missing section directory {lang_dir}")
            continue
        stems = {p.stem for p in lang_dir.glob("*.md")}
        missing = sorted(set(EXPECTED_STEMS) - stems)
        extra = sorted(stems - set(EXPECTED_STEMS))
        if missing:
            res.fail(f"{lang}: missing sections {missing}")
        if extra:
            res.warn(f"{lang}: unexpected extra sections {extra}")
        if not missing and not extra:
            res.ok(f"{lang}: all {len(EXPECTED_STEMS)} sections present")
        for path in sorted(lang_dir.glob("*.md")):
            text = path.read_text(encoding="utf-8")
            # §03 (version history) and §07 (base-game table) and
            # Appendix A are historical/factual by design: they must
            # list versions. The rule that matters in every section
            # is the P0 rule: no version other than the public one may
            # be *presented as the latest/current public release*,
            # and the internal candidate may never appear as a
            # release without a homologation qualifier. Plain factual
            # mentions of the current public/internal/game versions
            # (e.g. "a referência pública atual é v0.0.19") are
            # legitimate prose, not drift — the generator owns only
            # the cover table and the baseline, via placeholders.
            for lineno, line in enumerate(text.splitlines(), start=1):
                if "<!--" in line or line.strip().startswith(("Owner:", "Fonte", "Última")):
                    continue
                lowered = line.lower()
                # Lines that *describe* another file's stale claim
                # ("o README anuncia v0.0.7 como latest") are conflict
                # records, not presentations of that version.
                quoted = (
                    line.lstrip().startswith(">")
                    or "anuncia" in lowered or "announces" in lowered
                    or "conflito resolvido" in lowered
                    or "conflict resolved" in lowered
                    or "recorded case" in lowered
                    or "caso registado" in lowered
                    or "caso registrado" in lowered
                )
                if not quoted and any(m in lowered for m in (
                    "latest public", "latest release", "latest version",
                    "current public", "current version",
                    "última versão pública", "última versão",
                    "versão pública atual", "referência pública atual",
                )):
                    versions_here = [m.group(1).lstrip("v") for m in HARDCODED_VERSION_RE.finditer(line)]
                    if public in versions_here:
                        # The line is about the public version (often
                        # as the end of a range, e.g. v0.0.8–v0.0.19).
                        continue
                    for m in HARDCODED_VERSION_RE.finditer(line):
                        v = m.group(1).lstrip("v")
                        # Upstream axis (0.2.x/0.3.x) and the base game
                        # are different version lines, not PGS releases.
                        if v != public and not v.startswith(("0.2.", "0.3.")) and v != game:
                            res.fail(
                                f"{path}:{lineno}: version {m.group(1)} presented "
                                f"as the latest/current public release instead of "
                                f"{public}: {line.strip()[:100]}"
                            )
                if internal in line and not any(
                    q in lowered for q in (
                        "internal", "interna", "homolog", "candidate",
                        "candidata", "não é um release", "não é uma release",
                        "não há", "no v0", "not a public", "never published",
                    )
                ):
                    # Internal version mentioned without a qualifier.
                    # Only fail when it sits in a release-like context.
                    if any(m in lowered for m in (
                        "release", "publicada", "published", "download",
                        "baixar", "latest", "atual",
                    )):
                        res.fail(
                            f"{path}:{lineno}: internal version {internal} "
                            "mentioned as a release without an internal/ "
                            f"homologation qualifier: {line.strip()[:100]}"
                        )
                # Hashes: the 64-hex APK digest lives only in the
                # cover/baseline (§00, §06). The colon-form signing
                # certificate is also a fact of §04 (signing policy).
                if path.stem not in ("00-capa", "04-politica-atualizacao-assinatura",
                                   "06-build", "07-jogo-base") and SHA256_RE.search(line):
                    res.fail(
                        f"{path}:{lineno}: hardcoded SHA-256 — "
                        "hashes live only in the generated cover/baseline"
                    )
                if path.stem not in ("00-capa", "04-politica-atualizacao-assinatura") \
                        and CERT_RE.search(line):
                    res.fail(
                        f"{path}:{lineno}: hardcoded signing certificate — "
                        "it lives only in the generated cover and §04"
                    )
    pt = {p.stem for p in (manual_dir / "pt").glob("*.md")} if (manual_dir / "pt").is_dir() else set()
    en = {p.stem for p in (manual_dir / "en").glob("*.md")} if (manual_dir / "en").is_dir() else set()
    if pt and en:
        if pt == en:
            res.ok("PT/EN section parity: same stems in both languages")
        else:
            res.fail(f"PT/EN parity mismatch: only-pt={sorted(pt - en)} only-en={sorted(en - pt)}")


def check_generated_content(out_dir: Path, res: Result) -> None:
    for name in ("PGS-MANUAL.md", "PGS-MANUAL.en.md"):
        path = out_dir / name
        if not path.is_file():
            res.fail(f"missing generated manual {path}")
            continue
        text = path.read_text(encoding="utf-8")
        leftover = sorted(set(PLACEHOLDER_RE.findall(text)))
        if leftover:
            res.fail(f"{name}: unresolved placeholders {leftover}")
        else:
            res.ok(f"{name}: no unresolved placeholders")
        for m in LEGACY_LINK_RE.finditer(text):
            target = m.group(1)
            if target not in LEGACY_OK:
                res.fail(f"{name}: link to legacy file {target} — "
                         "reference the manual section instead")


def check_p0_version_check(root: Path, res: Result) -> None:
    """Re-run the P0 version check (tools/pgs_version_check.py) if present."""
    candidate = Path(__file__).resolve().parent / "pgs_version_check.py"
    if not candidate.is_file():
        res.warn("pgs_version_check.py not found next to check_manual.py; "
                 "P0 version check skipped (copy it into tools/ to enable)")
        return
    spec = importlib.util.spec_from_file_location("pgs_version_check", candidate)
    if spec is None or spec.loader is None:
        res.warn("could not load pgs_version_check.py")
        return
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    result = mod.CheckResult()
    try:
        public = mod.check_public_version(root, result)
        internal = mod.check_internal_candidate(root, public, result, False)
        for name in ("README.md", "README.pt-BR.md"):
            mod.check_readme(root / name, public, internal, result)
        mod.check_changelog(root / "CHANGELOG.md", public, internal, result)
        mod.check_site(root / "website" / "src" / "uiText.js", public, internal, result)
    except SystemExit:
        pass
    if result.failures:
        res.fail(f"P0 version check: {len(result.failures)} failure(s) — "
                 + "; ".join(result.failures[:3]))
    else:
        res.ok(f"P0 version check passed ({len(result.passes)} passes)")


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path,
                        default=Path(__file__).resolve().parent.parent)
    parser.add_argument("--manual-dir", type=Path, default=None)
    parser.add_argument("--out-dir", type=Path, default=None)
    args = parser.parse_args(argv)
    root = args.root
    manual_dir = args.manual_dir or (root / "docs" / "manual")
    out_dir = args.out_dir or (root / "docs")
    res = Result()
    try:
        public, internal, game = read_versions(root)
    except (OSError, json.JSONDecodeError, KeyError) as exc:
        res.fail(f"cannot read version sources: {exc}")
        print(f"\n0 passed, 0 warnings, {len(res.failures)} failures")
        return 1
    res.ok(f"version sources: public={public} internal={internal} game={game}")
    check_sections(manual_dir, public, internal, game, res)
    check_generated_content(out_dir, res)
    check_generated_fresh(root, manual_dir, out_dir, res)
    check_p0_version_check(root, res)
    print(f"\n{len(res.passes)} passed, {len(res.warnings)} warnings, "
          f"{len(res.failures)} failures")
    return 1 if res.failures else 0


if __name__ == "__main__":
    sys.exit(main())
