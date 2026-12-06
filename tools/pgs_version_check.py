#!/usr/bin/env python3
"""Check that PGS public/internal version references stay consistent.

Public source of truth: ``pgs/VERSION`` (e.g. ``0.0.19``).
Internal candidate: ``build-request.json`` (e.g. ``0.0.23``), when present.

The check fails when any public-facing surface (``README.md``,
``README.pt-BR.md``, ``CHANGELOG.md``, ``website/src/uiText.js``) still
announces an old version as the latest public release, presents the
internal candidate as a public release, or disagrees with
``pgs/VERSION``.

Historical mentions of old versions are allowed (for example a link to
``docs/releases/v0.0.7.md``), as long as they are not presented as the
current public release. The base-game version (for example
Pokémon GO ``0.439.0``) is a different version line and is ignored.

Usage:
    python3 tools/pgs_version_check.py [--root REPO_ROOT] [--require-internal]

Exit code 0 means every check passed; 1 means at least one check failed.
Warnings never change the exit code.

This script only reads files. It never writes, builds, or publishes.
"""

from __future__ import annotations

import argparse
import json
import re
import sys
from pathlib import Path

SEMVER_RE = re.compile(r"v?(\d+)\.(\d+)\.(\d+)\b")
VERSION_LINE_RE = re.compile(r"^\s*v?(\d+\.\d+\.\d+)\s*$")

# Words that mark a line as talking about the *latest* public release.
LATEST_MARKERS = (
    "latest public",
    "latest release",
    "latest version",
    "current public",
    "current version",
    "última versão pública",
    "última versão",
    "versão pública",
    "public release",
    "release público",
    "download",
    "baixar",
)

# Words that mark a line as talking about the *internal* candidate, so
# mentioning the internal version there is legitimate.
INTERNAL_MARKERS = (
    "internal",
    "interna",
    "homolog",
    "validation",
    "validação",
    "candidate",
    "candidata",
    "not a public release",
    "não é um release público",
    "not a public",
    "não é um release",
    "em homologação",
    "in homologation",
)

# Lines about the base game carry its own version (e.g. 0.439.0) and
# must not be confused with a PGS version.
BASE_GAME_MARKERS = (
    "pokémon go",
    "pokemon go",
    "jogo-base",
    "base game",
    "base-game",
)

README_FILES = ("README.md", "README.pt-BR.md")


class CheckResult:
    """One named check outcome."""

    def __init__(self) -> None:
        self.failures: list[str] = []
        self.warnings: list[str] = []
        self.passes: list[str] = []

    def fail(self, message: str) -> None:
        self.failures.append(message)
        print(f"FAIL: {message}")

    def warn(self, message: str) -> None:
        self.warnings.append(message)
        print(f"WARN: {message}")

    def ok(self, message: str) -> None:
        self.passes.append(message)
        print(f"PASS: {message}")

    @property
    def failed(self) -> bool:
        return bool(self.failures)


def parse_semver(text: str) -> tuple[int, int, int] | None:
    """Parse ``X.Y.Z`` (with optional leading ``v``) into a tuple."""
    match = SEMVER_RE.search(text)
    if not match:
        return None
    return (int(match.group(1)), int(match.group(2)), int(match.group(3)))


def semver_str(version: tuple[int, int, int]) -> str:
    return ".".join(str(part) for part in version)


def read_text(path: Path) -> str | None:
    try:
        return path.read_text(encoding="utf-8")
    except FileNotFoundError:
        return None
    except OSError as exc:
        raise SystemExit(f"error: cannot read {path}: {exc}") from exc


def line_has(line: str, markers: tuple[str, ...]) -> bool:
    lowered = line.lower()
    return any(marker in lowered for marker in markers)


def versions_on_line(line: str) -> list[tuple[int, int, int]]:
    return [
        (int(m.group(1)), int(m.group(2)), int(m.group(3)))
        for m in SEMVER_RE.finditer(line)
    ]


def find_version_in_json(data, depth: int = 0) -> tuple[int, int, int] | None:
    """Best-effort search for a ``version`` key in parsed JSON."""
    if depth > 4 or not isinstance(data, dict):
        return None
    for key in ("version", "pgs_version", "candidate_version"):
        value = data.get(key)
        if isinstance(value, str):
            parsed = parse_semver(value)
            if parsed is not None:
                return parsed
    for value in data.values():
        if isinstance(value, dict):
            found = find_version_in_json(value, depth + 1)
            if found is not None:
                return found
    return None


def check_public_version(root: Path, result: CheckResult) -> tuple[int, int, int]:
    """pgs/VERSION is the public source of truth; it must be a semver."""
    version_path = root / "pgs" / "VERSION"
    text = read_text(version_path)
    if text is None:
        result.fail(f"{version_path} is missing; it is the public version source")
        raise SystemExit(1)
    stripped = text.strip()
    if not VERSION_LINE_RE.match(stripped):
        result.fail(f"{version_path} must contain a single X.Y.Z version, got: {stripped!r}")
        raise SystemExit(1)
    public = parse_semver(stripped)
    assert public is not None
    result.ok(f"public version from pgs/VERSION is {semver_str(public)}")

    code_path = root / "pgs" / "PGS_LAST_VERSION_CODE"
    code_text = read_text(code_path)
    if code_text is None:
        result.warn(f"{code_path} is missing; versionCode drift cannot be checked")
    elif not code_text.strip().isdigit():
        result.fail(f"{code_path} must contain only digits, got: {code_text.strip()!r}")
    else:
        result.ok(f"pgs/PGS_LAST_VERSION_CODE is {code_text.strip()}")
    return public


def check_internal_candidate(
    root: Path, public: tuple[int, int, int], result: CheckResult, require_internal: bool
) -> tuple[int, int, int] | None:
    """build-request.json tracks the internal candidate; it must stay ahead."""
    request_path = root / "build-request.json"
    text = read_text(request_path)
    if text is None:
        message = f"{request_path} is missing; internal candidate cannot be checked"
        if require_internal:
            result.fail(message)
        else:
            result.warn(message)
        return None
    try:
        data = json.loads(text)
    except json.JSONDecodeError as exc:
        result.fail(f"{request_path} is not valid JSON: {exc}")
        return None
    internal = find_version_in_json(data)
    if internal is None:
        raw = re.search(r'"version"\s*:\s*"v?(\d+\.\d+\.\d+)"', text)
        if raw is not None:
            internal = parse_semver(raw.group(1))
    if internal is None:
        result.fail(f"could not determine an internal version in {request_path}")
        return None
    if internal < public:
        result.fail(
            f"internal candidate {semver_str(internal)} in {request_path} is older "
            f"than public version {semver_str(public)}"
        )
    elif internal == public:
        result.warn(
            f"internal candidate {semver_str(internal)} equals the public version; "
            "no newer internal build is tracked"
        )
    else:
        result.ok(
            f"internal candidate {semver_str(internal)} is ahead of "
            f"public {semver_str(public)}"
        )
    return internal


def check_readme(
    path: Path,
    public: tuple[int, int, int],
    internal: tuple[int, int, int] | None,
    result: CheckResult,
) -> None:
    """README must name the public version and never present another as latest."""
    text = read_text(path)
    if text is None:
        result.fail(f"{path} is missing")
        return
    public_str = semver_str(public)
    failures_before = len(result.failures)
    if public_str not in text:
        result.fail(f"{path} does not mention public version {public_str}")
    elif f"releases/tag/v{public_str}" in text:
        result.ok(f"{path} links the public release v{public_str}")
    else:
        result.warn(f"{path} mentions {public_str} but has no releases/tag/v{public_str} link")

    for lineno, line in enumerate(text.splitlines(), start=1):
        if line_has(line, BASE_GAME_MARKERS):
            continue
        for version in versions_on_line(line):
            if version == public:
                continue
            if internal is not None and version == internal:
                if not line_has(line, INTERNAL_MARKERS):
                    result.fail(
                        f"{path}:{lineno}: internal version {semver_str(version)} is "
                        "mentioned without an internal/homologation qualifier"
                    )
                continue
            if line_has(line, LATEST_MARKERS):
                result.fail(
                    f"{path}:{lineno}: version {semver_str(version)} is presented "
                    f"as the latest/download version instead of {public_str}: {line.strip()}"
                )
    if len(result.failures) == failures_before:
        result.ok(f"{path} has no stale version presented as the latest public release")


def check_changelog(
    path: Path,
    public: tuple[int, int, int],
    internal: tuple[int, int, int] | None,
    result: CheckResult,
) -> None:
    """CHANGELOG must record the public version and not release the internal one."""
    text = read_text(path)
    if text is None:
        result.fail(f"{path} is missing")
        return
    public_str = semver_str(public)
    if public_str not in text:
        result.fail(f"{path} has no entry for public version {public_str}")
    else:
        result.ok(f"{path} records public version {public_str}")
    if internal is not None:
        internal_str = semver_str(internal)
        heading = re.compile(
            rf"^#{{1,3}}\s+.*v?{re.escape(internal_str)}\b", re.MULTILINE
        )
        if heading.search(text):
            result.fail(
                f"{path} has a release heading for internal version {internal_str}; "
                "the internal candidate must not appear as a released version"
            )


def check_site(
    path: Path,
    public: tuple[int, int, int],
    internal: tuple[int, int, int] | None,
    result: CheckResult,
) -> None:
    """website/src/uiText.js must not announce a stale or internal version as public."""
    text = read_text(path)
    if text is None:
        result.fail(f"{path} is missing")
        return
    public_str = semver_str(public)
    failures_before = len(result.failures)
    for lineno, line in enumerate(text.splitlines(), start=1):
        if line_has(line, BASE_GAME_MARKERS):
            continue
        for version in versions_on_line(line):
            if version == public:
                continue
            if internal is not None and version == internal:
                if not line_has(line, INTERNAL_MARKERS):
                    result.fail(
                        f"{path}:{lineno}: internal version {semver_str(version)} is "
                        "mentioned without an internal/homologation qualifier"
                    )
                continue
            if "afterbuild" in line.lower() or line_has(line, LATEST_MARKERS):
                result.fail(
                    f"{path}:{lineno}: version {semver_str(version)} is presented "
                    f"as the public release instead of {public_str}: {line.strip()}"
                )
    tag_match = re.search(r"currentTag\s*=\s*['\"]v?(\d+\.\d+\.\d+)['\"]", text)
    if tag_match is not None:
        tag_version = parse_semver(tag_match.group(1))
        if tag_version != public:
            result.fail(
                f"{path}: currentTag is {tag_match.group(1)} but the public "
                f"version is {public_str}"
            )
        else:
            result.ok(f"{path}: currentTag matches public version {public_str}")
    elif public_str in text:
        result.ok(f"{path} mentions public version {public_str}")
    elif "currentTag" in text:
        result.warn(
            f"{path} uses currentTag but its value is not defined in this file; "
            "verify the tag source (build-time injection or another module) "
            f"resolves to {public_str}"
        )
    else:
        result.fail(f"{path} does not reference public version {public_str}")
    if len(result.failures) == failures_before:
        result.ok(f"{path} has no stale version presented as the public release")


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(
        description="Fail if PGS version references diverge from pgs/VERSION."
    )
    parser.add_argument(
        "--root",
        type=Path,
        default=Path(__file__).resolve().parent.parent,
        help="repository root (default: parent of the tools/ directory)",
    )
    parser.add_argument(
        "--require-internal",
        action="store_true",
        help="fail when build-request.json is missing instead of warning",
    )
    args = parser.parse_args(argv)
    root = args.root

    result = CheckResult()
    public = check_public_version(root, result)
    internal = check_internal_candidate(root, public, result, args.require_internal)
    for name in README_FILES:
        check_readme(root / name, public, internal, result)
    check_changelog(root / "CHANGELOG.md", public, internal, result)
    check_site(root / "website" / "src" / "uiText.js", public, internal, result)

    print(
        f"\n{len(result.passes)} passed, {len(result.warnings)} warnings, "
        f"{len(result.failures)} failures "
        f"(public={semver_str(public)}"
        + (f", internal={semver_str(internal)}" if internal else ", internal=unknown")
        + ")"
    )
    return 1 if result.failed else 0


if __name__ == "__main__":
    sys.exit(main())
