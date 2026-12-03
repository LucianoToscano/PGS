"""Bounded public fork and branch metadata watch. Never fetch or merge source."""
from concurrent.futures import ThreadPoolExecutor
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
from urllib.parse import urlsplit
from urllib.request import Request, urlopen
from pgs_upstream_monitor import UPSTREAM, revision

ROOT = Path(__file__).resolve().parents[1]
INVENTORY = ROOT / "docs" / "PGS_FORK_INVENTORY.json"
MAX_REPOS = 100
MAX_BRANCHES = 300
MAX_RESPONSE = 2 * 1024 * 1024


def repository(value):
    if not isinstance(value, str) or not re.fullmatch(r"[A-Za-z0-9-]{1,39}/[A-Za-z0-9_.-]{1,100}", value):
        raise ValueError("Invalid public repository name")
    name = value.split("/")[1]
    if name in (".", "..") or name.lower().endswith(".git"):
        raise ValueError("Invalid repository name")
    return value


def branch(value):
    # Git already validates names from ls-remote; reject control characters,
    # whitespace and traversal in both live and saved data.
    if not isinstance(value, str) or not value or len(value) > 1024 or value.startswith("/") or value.endswith("/"):
        raise ValueError("Invalid branch name")
    if any(ord(c) < 33 or ord(c) == 127 or c in "~^:?*[\\" for c in value):
        raise ValueError("Invalid branch character")
    if ".." in value or "@{" in value or any(not p or p.startswith(".") or p.endswith(".lock") for p in value.split("/")):
        raise ValueError("Invalid branch component")
    return value


def baseline(data):
    result = {}
    for row in data["repositories"]:
        name = repository(row["repo"])
        key = name.casefold()
        if key in result:
            raise ValueError("Duplicate repository in inventory")
        refs = {}
        for entry in row["refs"]:
            ref = branch(entry["name"])
            if ref in refs:
                raise ValueError("Duplicate branch in inventory")
            refs[ref] = revision(entry["sha"])
        result[key] = (name, refs)
    if len(result) > MAX_REPOS:
        raise ValueError("Inventory exceeds bound")
    return result


def read_page(url):
    request = Request(url, headers={"Accept": "application/vnd.github+json",
                                    "User-Agent": "PGS-read-only-fork-watch",
                                    "X-GitHub-Api-Version": "2022-11-28"})
    with urlopen(request, timeout=12) as response:
        raw = response.read(MAX_RESPONSE + 1)
    if len(raw) > MAX_RESPONSE:
        raise ValueError("Fork metadata exceeds response bound")
    return json.loads(raw)


def discover(fetch=read_page):
    origin = repository(urlsplit(UPSTREAM).path.lstrip("/").removesuffix(".git"))
    result = []
    # Two bounded pages. A full last page is explicitly incomplete.
    for page in (1, 2):
        rows = fetch("https://api.github.com/repos/" + origin + "/forks?per_page=100&page=" + str(page))
        if not isinstance(rows, list) or len(rows) > 100:
            raise ValueError("Unexpected public fork response")
        result.extend(repository(row["full_name"]) for row in rows if row.get("private") is False)
        if len(rows) < 100:
            return result, True
    return result, False


def parse_heads(output):
    if len(output.encode("utf-8")) > MAX_RESPONSE:
        raise ValueError("Branch listing exceeds response bound")
    refs = {}
    for line in output.splitlines():
        fields = line.split("\t")
        if len(fields) != 2 or not fields[1].startswith("refs/heads/"):
            raise ValueError("Unexpected remote reference")
        name = branch(fields[1][len("refs/heads/"):])
        if name in refs:
            raise ValueError("Duplicate remote branch")
        refs[name] = revision(fields[0])
        if len(refs) > MAX_BRANCHES:
            raise ValueError("Branch listing exceeds branch bound")
    return refs


def remote_heads(name):
    name = repository(name)
    env = dict(os.environ, GIT_TERMINAL_PROMPT="0")
    output = subprocess.run(["git", "-c", "credential.helper=", "-c", "http.followRedirects=false",
                             "ls-remote", "--heads", "https://github.com/" + name + ".git"],
                            capture_output=True, text=True, encoding="utf-8", errors="strict",
                            check=True, timeout=15, env=env)
    return parse_heads(output.stdout)


def inspect(name, previous, read=remote_heads):
    try:
        current = read(name)
        if not isinstance(current, dict):
            raise ValueError("Invalid branch listing")
        # Preserve the distinction between a remote listing and a code audit.
        rows = [{"branch": ref, "previous": previous.get(ref), "current": sha,
                 "status": "unchanged" if previous.get(ref) == sha else
                           "changed" if ref in previous else "new"}
                for ref, sha in sorted(current.items())]
        rows.extend({"branch": ref, "previous": previous[ref], "current": None,
                     "status": "not_listed"} for ref in sorted(previous.keys() - current.keys()))
        return {"repository": name, "status": "listed", "branches": rows}
    except (OSError, subprocess.SubprocessError, ValueError, UnicodeError, TypeError):
        # Do not publish stderr/credentials or confuse access failure with deletion.
        return {"repository": name, "status": "unavailable", "branches": []}


def scan(data, additional=(), discovery=discover, read=remote_heads):
    known = baseline(data)
    discovery_ok = False
    discovered = []
    try:
        discovered, discovery_ok = discovery()
        discovered = [repository(name) for name in discovered]
    except (OSError, ValueError, TypeError, KeyError):
        discovered = []
    combined = dict(known)
    for name in list(additional) + discovered:
        name = repository(name)
        combined.setdefault(name.casefold(), (name, {}))
    # Existing historical sources always take priority over newly discovered sources.
    names = list(combined.values())[:MAX_REPOS]
    capped = len(combined) > MAX_REPOS
    with ThreadPoolExecutor(max_workers=6) as pool:
        results = list(pool.map(lambda item: inspect(item[0], item[1], read), names))
    results.sort(key=lambda row: row["repository"].casefold())
    unavailable = sum(row["status"] != "listed" for row in results)
    changed = sum(ref["status"] != "unchanged" for row in results for ref in row["branches"])
    return {"scope": "public branch metadata against historical inventory, not source review",
            "baseline_date": data.get("reviewed_on"), "discovery_complete": discovery_ok,
            "repository_cap_reached": capped, "repositories_requested": len(names),
            "unavailable_repositories": unavailable, "changed_or_missing_refs": changed,
            "coverage": "complete_for_requested_list" if discovery_ok and not capped and not unavailable else "partial",
            "source_modified": False, "merge_performed": False, "repositories": results}



# Activity is independent of Git refs. A reviewed report is supplied explicitly;
# observation never advances the reviewed baseline or changes a repository.
ACTIVITY_ENDPOINTS = {
    "pull": "pulls?state=all&sort=updated&direction=desc",
    "issue": "issues?state=all&sort=updated&direction=desc",
    "comment": "issues/comments?sort=updated&direction=desc",
    "release": "releases?",
}
ACTIVITY_PAGE_SIZE = 30
ACTIVITY_MAX_PAGES = 2


def activity_item(name, kind, row):
    if kind == "issue" and "pull_request" in row:
        return None
    item_id = row["id"]
    if type(item_id) is not int or item_id <= 0:
        raise ValueError("Invalid activity ID")
    fields = ("updated_at", "created_at", "state", "merged_at", "closed_at",
              "number", "published_at", "tag_name", "target_commitish",
              "draft", "prerelease", "name", "title", "body")
    # Only digest the selected metadata; never emit external text or identities.
    selected = {key: row[key] for key in fields if key in row}
    digest = hashlib.sha256(json.dumps(selected, sort_keys=True,
                                      ensure_ascii=True).encode("ascii")).hexdigest()
    state = row.get("state") if kind in ("pull", "issue") else None
    if kind == "pull" and row.get("merged_at"):
        state = "merged"
    if kind in ("pull", "issue") and state not in ("open", "closed", "merged"):
        raise ValueError("Unknown activity state")
    if kind == "release":
        if row.get("draft") is not False or type(row.get("prerelease")) is not bool:
            raise ValueError("Expected public release")
        state = "prerelease" if row["prerelease"] else "release"
    stamp = row.get("updated_at") or row.get("published_at") or row.get("created_at")
    if not isinstance(stamp, str) or not re.fullmatch(r"[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}Z", stamp):
        raise ValueError("Invalid activity timestamp")
    return {"key": f"{name.casefold()}:{kind}:{item_id}", "kind": kind,
            "id": item_id, "state": state, "timestamp": stamp, "digest": digest}


def activity_watch(names, previous=None, fetch=read_page):
    known = {}
    for row in (previous or {}).get("items", []):
        key, digest = row["key"], row["digest"]
        if (not isinstance(key, str) or key in known or not isinstance(digest, str)
                or not re.fullmatch(r"[0-9a-f]{64}", digest)):
            raise ValueError("Invalid reviewed activity baseline")
        known[key] = digest
    if len(known) > 720:
        raise ValueError("Reviewed activity baseline exceeds bound")
    unique = {}
    for name in names:
        name = repository(name)
        unique.setdefault(name.casefold(), name)
    if not unique or len(unique) > 3:
        raise ValueError("Select one to three public repositories")
    items, coverage = {}, []
    for name in unique.values():
        for kind, endpoint in ACTIVITY_ENDPOINTS.items():
            complete, error = False, None
            try:
                for page in range(1, ACTIVITY_MAX_PAGES + 1):
                    separator = "" if endpoint.endswith("?") else "&"
                    url = ("https://api.github.com/repos/" + name + "/" + endpoint +
                           separator + f"per_page={ACTIVITY_PAGE_SIZE}&page={page}")
                    rows = fetch(url)
                    if not isinstance(rows, list) or len(rows) > ACTIVITY_PAGE_SIZE:
                        raise ValueError("Unexpected activity response")
                    for row in rows:
                        item = activity_item(name, kind, row)
                        if item is not None:
                            # The first occurrence is the newest in updated listings.
                            items.setdefault(item["key"], item)
                    if len(rows) < ACTIVITY_PAGE_SIZE:
                        complete = True
                        break
            except (OSError, ValueError, TypeError, KeyError, AttributeError) as exc:
                status = getattr(exc, "code", None)
                error = status if type(status) is int else "invalid_or_unavailable"
            coverage.append({"repository": name, "kind": kind,
                             "complete": complete, "error": error})
    for key, item in items.items():
        item["change"] = ("unreviewed" if previous is None else
                          "new" if key not in known else
                          "unchanged" if known[key] == item["digest"] else "changed")
    # Missing records may be outside the bounded window; never infer deletion.
    return {"scope": "bounded public activity metadata; no source review",
            "coverage": "complete_for_requested_list" if all(r["complete"] for r in coverage) else "partial",
            "endpoints": coverage, "items": [items[key] for key in sorted(items)],
            "reviewed_baseline_supplied": previous is not None,
            "source_modified": False, "merge_performed": False}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--additional", default="", help="Optional comma-separated public owner/repository names")
    parser.add_argument("--activity", action="store_true", help="Read bounded public activity instead of branch refs")
    parser.add_argument("--activity-baseline", type=Path, help="Explicitly reviewed activity report")
    args = parser.parse_args()
    additional = [x.strip() for x in args.additional.split(",") if x.strip()]
    if args.activity:
        origin = repository(urlsplit(UPSTREAM).path.lstrip("/").removesuffix(".git"))
        previous = None
        if args.activity_baseline:
            with args.activity_baseline.open("rb") as stream:
                raw = stream.read(MAX_RESPONSE + 1)
            if len(raw) > MAX_RESPONSE:
                raise ValueError("Activity baseline exceeds size bound")
            previous = json.loads(raw)
        print(json.dumps(activity_watch([origin] + additional, previous), ensure_ascii=True, indent=2))
        return
    if args.activity_baseline:
        parser.error("--activity-baseline requires --activity")
    if len(additional) > MAX_REPOS:
        raise ValueError("Too many additional repositories")
    data = json.loads(INVENTORY.read_text(encoding="utf-8"))
    print(json.dumps(scan(data, additional), ensure_ascii=True, indent=2))


if __name__ == "__main__":
    main()
