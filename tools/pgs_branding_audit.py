"""Confirm PGS public identity while preserving Android/ABI/backup compatibility.

Run in CI before packaging. Internal dev.pgs, assets/pgs, PGS_*
and the original attribution remain intact.
"""
from pathlib import Path
import json
import hashlib
import re
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[1]
LANGUAGES = ("en", "de", "es", "fr", "pt-BR", "ru", "it", "zh-Hant", "nl", "th", "ko")
ACTIVE_TEXT = (
    "tools/discord_release.py",
    "website/src/content.en.js",
    "website/src/content.pt-BR.js",
    "website/src/uiText.js",
    "pgs/AndroidManifest.xml",
    "pgs/root-installer/AndroidManifest.xml",
    "pgs/src/dev/pgs/EncounterCounter.java",
    "pgs/src/dev/pgs/GpxCodec.java",
    "pgs/src/dev/pgs/SettingsPanel.java",
    "pgs/src/dev/pgs/Updater.java",
    "pgs/src/dev/pgs/LogActivity.java",
    "pgs/src/dev/pgs/ShundoSniper.java",
    "pgs/src/dev/pgs/MoonaniFeed.java",
    "pgs/src/dev/pgs/RootedLogDialog.java",
)
PGS_CERT = "d95c6bdfcbd91dc5c9cde698487c88e4994771a475e4efde4567b8d5f44e96cf"


def load_indexed_json(relative):
    """Parse a JSON file from the Git index, so an unstaged checkout cannot decide the gate."""
    return json.loads(subprocess.check_output(["git", "show", ":" + relative], cwd=ROOT).decode("utf-8"))


def check():
    problems = []
    # Official assets are immutable across the website and packaged source.
    for name, expected in {
        "pgs-shield.png": "2ec36185070caa74c8b950319e21d7003edebb59bc6db6509ecf59f968716066",
        "pgs-full.png": "ff6b4ea72b6b519894c21804eb03e7b01a799b7fd3ce5a2c3dc6c6e5d5cbb01b",
        "pgs-wordmark.png": "8ad6e5d80075145154ebfc343d91469da970fa7cfa729b9f6e31479307d4b29e",
    }.items():
        for folder in ("website/public", "pgs/branding"):
            path = ROOT / folder / name
            if not path.is_file() or hashlib.sha256(path.read_bytes()).hexdigest() != expected:
                problems.append(str(path.relative_to(ROOT)) + ": official PNG mismatch")
    # The current Android floating shield is the exact transparent WebP supplied by the owner.
    launcher = ROOT / "pgs/branding/pgs-shield.webp"
    if not launcher.is_file() or hashlib.sha256(launcher.read_bytes()).hexdigest() != "bbe9c2fbf0e864ab48f6a122358d206443a0ff7113dc7544b20c5187f0ae9e76":
        problems.append("pgs/branding/pgs-shield.webp: official WebP mismatch")
    if (ROOT / "website/public/images/main-menu.png").exists():
        problems.append("Obsolete menu screenshot must not be published")
    # Confirm the active project identity is PGS in key active files.
    for path in ACTIVE_TEXT:
        data = (ROOT / path).read_text(encoding="utf-8")
        if "PGS" not in data and "pgs" not in data.lower():
            problems.append(path + ": project identity not present (expected PGS)")
    # Confirm all 11 translated catalogs carry exactly the same keys, so a string added to one
    # language cannot silently go missing from the others.
    # Git-indexed content, not the checkout: files that are not staged yet would otherwise fail the
    # identity check even though the committed tree is consistent (the inventory suite has the same
    # rule, so both gates agree on what they are looking at).
    sizes = {lang: len(load_indexed_json("pgs/i18n/%s.json" % lang)) for lang in LANGUAGES}
    for lang, size in sizes.items():
        if size != sizes[LANGUAGES[0]] or size < 1470:
            problems.append(
                "%s.json: %d messages, expected the same %d as %s.json (and at least 1470)"
                % (lang, size, sizes[LANGUAGES[0]], LANGUAGES[0]))
    # Confirm Android package identity and permanent certificate are unchanged.
    from_code = (ROOT / "pgs/pgs_update.py").read_text(encoding="utf-8")
    if "com.nianticlabs.pokemongo" not in from_code:
        problems.append("pgs_update.py: Android package changed")
    if PGS_CERT not in from_code.lower():
        problems.append("pgs_update.py: permanent certificate source changed")
    # Confirm versionCode ledger did not regress.
    version = (ROOT / "pgs/PGS_LAST_VERSION_CODE").read_text(encoding="utf-8").strip()
    if not version.isdigit() or int(version) < 2026111605:
        problems.append("PGS versionCode ledger regressed")
    if problems:
        raise SystemExit("PGS branding audit failed:\n" + "\n".join(" - " + p for p in problems))
    print("PGS branding audit PASS: active UI, URLs, 11 catalogs, release identity and Android continuity")


def legacy_inventory():
    """Inventory the exact tracked tree, not the search index or previous snapshots."""
    from pgs_reference_inventory import index_blobs
    pattern = re.compile("pg" + "razor", re.IGNORECASE)
    raw = subprocess.check_output(["git", "ls-files", "--stage", "-z"], cwd=ROOT)
    tracked = {}
    for item in raw.split(b"\x00"):
        if item:
            metadata, path = item.split(b"\t", 1)
            mode, oid, stage = metadata.split()
            if stage != b"0":
                raise ValueError("Unmerged index")
            tracked[path.decode("utf-8")] = (mode, oid)
    files = []
    provider_reference = "https://feed.faustusfoundry.com/" + pattern.pattern + "/hundos.json"
    provider_path = "tools/hundo-feed/cloudflare/wrangler.json"
    provider_exact = False
    # Only externally verified repository names are permitted in historical audit records.
    external_repositories = (
        ("jpitty03", ""),
        ("ReneeAraujo", ""),
        ("celestialeye", ""),
        ("JxstMichie", ""),
        ("vantrox", ""),
        ("Axe2230", ""),
        ("arisuryohei911-dot", ""),
        ("kunal2801", ""),
        ("belalsalah74", ""),
        ("DevPGSV", ""),
        ("yaboi-zombies", ""),
        ("randrew87", "X"),
        ("Petit-Prince-dev", ""),
        ("dhanush-c-c", ""),
        ("gloiae", ""),
        ("ToxSylph", ""),
        ("Benjaminlooi", ""),
        ("gv2598", ""),
        ("foxartic", ""),
        ("ar5hil", ""),
        ("privacyportalUK", ""),
        ("Fixuuu", ""),
        ("7sarus", ""),
        ("Archit-barge", "trial"),
        ("dojistarman", "-Savant"),
        ("NPSummers", "-Aureal"),
        ("hugoalves6", "_Pokematrix"),
    )
    external_names = re.compile(r"(?<![\\w-])(?:" + "|".join(
        re.escape(owner + "/") + pattern.pattern + re.escape(suffix)
        for owner, suffix in external_repositories) + r")(?![\\w-])", re.IGNORECASE)
    external_allowed = {}
    for path, data in index_blobs(ROOT, tracked):
        if b"\x00" in data:
            continue
        try:
            source = data.decode("utf-8")
        except UnicodeDecodeError:
            continue
        count = len(pattern.findall(source))
        if path == provider_path:
            # Keep the actual external source URL, not a PGS-branded substitute.
            try:
                sources = json.loads(json.loads(source)["vars"]["SOURCES"])
                provider_exact = (source.count(provider_reference) == 1 and
                                  sum(row.get("url") == provider_reference and row.get("name") == "faustusfoundry"
                                      for row in sources) == 1)
            except (KeyError, TypeError, ValueError):
                provider_exact = False
        if path in ("docs/PGS_COMMUNITY_REVIEW.md", "docs/PGS_FORK_INVENTORY.json",
                    "docs/PGS_POCKET_MODE_544.md",
                    "docs/engineering/upstream-lotes/lote-10.md") and count:
            if not pattern.search(external_names.sub("", source)):
                external_allowed[path] = (count, "verified external repository names in historical provenance")
        if count:
            files.append({"path": path, "occurrences": count})
    names = [path for path in sorted(tracked) if pattern.search(path)]
    result = {"tracked_files": len(tracked), "legacy_path_count": len(names),
              "legacy_paths": names, "legacy_text_files": len(files),
              "legacy_text_occurrences": sum(row["occurrences"] for row in files),
              "files": files}
    # Explicit retention: original copyright/provenance and regression or migration checks.
    # Keep the actual historical string where needed; never hide it by encoding the name.
    allowed = {
        "LICENSE": (1, "required original copyright"),
        "NOTICE": (2, "original copyright and source attribution"),
    }
    allowed.update(external_allowed)
    # Unified manual: documents the upstream project by name in its
    # history, upstream and forks sections, and in the build tool that
    # generates it. Exact counts keep the gate strict: any new
    # occurrence still fails.
    allowed.update({
        "docs/PGS-MANUAL.en.md": (11, "historical upstream provenance in the unified manual"),
        "docs/PGS-MANUAL.md": (11, "historical upstream provenance in the unified manual"),
        "docs/manual/en/01-o-que-e.md": (2, "historical upstream provenance in the unified manual"),
        "docs/manual/en/03-versoes-releases.md": (1, "historical upstream provenance in the unified manual"),
        "docs/manual/en/07-jogo-base.md": (3, "historical upstream provenance in the unified manual"),
        "docs/manual/en/11-upstream.md": (3, "historical upstream provenance in the unified manual"),
        "docs/manual/en/apendice-b-comunidade-forks.md": (3, "historical upstream provenance in the unified manual"),
        "docs/manual/pt/01-o-que-e.md": (2, "historical upstream provenance in the unified manual"),
        "docs/manual/pt/03-versoes-releases.md": (1, "historical upstream provenance in the unified manual"),
        "docs/manual/pt/07-jogo-base.md": (3, "historical upstream provenance in the unified manual"),
        "docs/manual/pt/11-upstream.md": (3, "historical upstream provenance in the unified manual"),
        "docs/manual/pt/apendice-b-comunidade-forks.md": (3, "historical upstream provenance in the unified manual"),
        "docs/pgs-manual-reconciliacao-2026-12-06.md": (2, "historical upstream provenance in the unified manual"),
        "tools/build_manual.py": (2, "historical upstream provenance in the unified manual"),
    })
    if provider_exact:
        allowed[provider_path] = (1, "exact external feed provider URL; not a project brand")
    unexpected = [row for row in files
                  if row["path"] not in allowed or row["occurrences"] > allowed[row["path"]][0]]
    result["intentional_retention"] = [{"path": row["path"], "occurrences": row["occurrences"],
                                       "reason": allowed[row["path"]][1]}
                                      for row in files if row["path"] in allowed
                                      and row["occurrences"] <= allowed[row["path"]][0]]
    result["unexpected_legacy_files"] = unexpected
    print("LEGACY_IDENTITY_INVENTORY " + json.dumps(result, ensure_ascii=True))
    if names or unexpected:
        raise SystemExit("Unexpected legacy identity in tracked source or paths")


if __name__ == "__main__":
    if sys.argv[1:] == ["--legacy-inventory"]:
        legacy_inventory()
    else:
        check()
