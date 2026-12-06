# 13 — Contributing and governance

- **Owner:** Luciano Toscano
- **Last review:** 2026-12-06
- **Source(s):** `CONTRIBUTING.md`, `CONTRIBUTING.pt-BR.md`, `.github/pull_request_template.md`, `docs/PGS_REPOSITORY_SETTINGS.md`, `~/workspace/pgs-p0/03-governanca/README.md` (prepared files, not yet applied)

## How to contribute

PGS accepts contributions by pull request to the `LucianoToscano/PGS` repository. For the React site and its
independent GitHub Pages workflow, see `website/README.md`: site pushes publish the site, not an APK release.

### Expectations for each PR

- **One PR, one subject:** one feature, one bug fix, or one coherent maintenance task. Split unrelated
  features, cleanup, dependency updates, and broad formatting into separate PRs.
- **Describe the problem and the resulting behavior.** For fixes, include reproduction steps and the expected
  result; link a relevant issue when one exists.
- **Explain implementation choices, compatibility changes, and known limitations.** Include screenshots or a
  short recording for visible UI changes, with private information removed.
- **CHANGELOG:** add a concise entry under **Unreleased** in `CHANGELOG.md` for user-facing app changes,
  following the release-note conventions in `docs/releases/README.md`. Documentation-only or internal tooling changes need no entry unless they affect users.
- **Documentation in the same PR:** update `README.md` and the relevant usage guides when adding, changing, or
  removing a feature; distinguish unreleased behavior from the published app. If documentation does not need to
  change, say why in the PR.
- **Tests:** add or update meaningful regression tests for behavior changes. Documentation-only and minor
  cosmetic changes do not require artificial tests.
- **Report the checks:** run the relevant checks and report exact commands and results. Separate automated
  results, compilation, and actual device observations; list anything not tested and why.
- **Review the final diff** for unrelated edits, generated files, private data, and obsolete code.
- **Use the PR template** to provide this information. Passing CI does not replace review or prove in-game
  functionality.
- **Version bumps and releases are a maintainer task:** do not bundle publishing or release-tag changes into a
  feature PR unless requested.

## PR template and issue templates

| Artifact | Status as of 2026-12-06 |
| --- | --- |
| `.github/pull_request_template.md` | **Exists** in the repo |
| Issue templates (`.github/ISSUE_TEMPLATE/`) | **Do not exist** in the repo. P0 prepared `bug_report.md` and `feature_request.md` in `~/workspace/pgs-p0/03-governanca/`, not yet applied |
| `CONTRIBUTING.md` / `CONTRIBUTING.pt-BR.md` | Exist; the EN one says "Use the PR template" |

## Repository governance

| Artifact | Status as of 2026-12-06 |
| --- | --- |
| `.github/CODEOWNERS` | **Does not exist** in the repo. P0 prepared an initial proposal of `@LucianoToscano` for everything — **pending confirmation** by the owner (or other reviewers per area) |
| `.github/dependabot.yml` | **Does not exist** in the repo. Prepared in P0; after merge, enable Dependabot in Settings → Code security → Dependabot. Confirmation that `website/package-lock.json` exists on main was pending (HTTP 429 rate limit) |
| `.github/workflows/codeql.yml` | **Does not exist** in the repo. Prepared in P0 with `github/codeql-action/*` at tag `v3` (no invented SHA); replace with a SHA after verification or via a Dependabot PR. Java/C++ were left out of the first version — decision pending |
| `SECURITY.md` | **Does not exist** in the repo. Prepared in P0 (see section 12) |
| Proposed `.gitignore` | Prepared in P0 (`.gitignore.proposto`); apply as `.gitignore` at the root |
| Central gate | P0 prepared `PATCH-central-gate.md`: apply to `.github/workflows/central-gate.yml` and delete/fix the legacy workflows |

**Applying the P0 package:** branch from main `55b43b91`, copy the files to their destinations, open a PR, wait for
CI and the owner's review. Nothing in the package was pushed to the repo as of 2026-12-06.

**Decisions pending from the owner:** security email (define one or keep Advisory + Discord); CODEOWNERS;
legacy v0.0.2/v0.0.3 workflows (delete or fix); Dependabot npm for `/website`; CodeQL scope (Java/C++).

## Validation and CI

For code changes, run `python -B tools/check.py`. Android UI changes also require `python -B pgs/build.py`. Native
behavior changes need the relevant native fixtures and, when available, verification on Android and MuMu. Report
the device, game version, and scenarios tested. If a device or live scenario is unavailable, record that limitation
explicitly rather than claiming it works.

For website changes, follow `website/README.md`, including its build and applicable tests.

CI pins `PGS_BUILD_TOOLS=36.0.0` and `PGS_ANDROID_PLATFORM=android-36`. Set the same values locally when
reproducing CI; local defaults currently select the installed 36.1 SDK. Keep generated outputs ignored, and use
`pgs/cleanup.ps1` after packaging, with the deployed/rollback retention pins preserved.

## Repository and runtime rules

- Do not submit game APKs/assets, signing keys, private logs, account details, or coordinates. The source
  artifact builder fails if generated/private files are Git-visible. Keep third-party provenance and license
  notices intact.
- Native changes must validate metadata and preserve foreground/map leases, GC ownership, cancellation, and
  error handling. Destructive inventory automation must keep uncertain data and honor selected protection
  rules. Never use an automated test to spend balls, transfer live Pokémon, or change a user's inventory.
- Use `PGS` for display names and `dev.pgs` for Java packages. Preserve the public `Control` bridge API and
  existing saved-setting keys when moving code into smaller classes. Changes to the supported game version
  need updated contracts and explicit device testing.
- APK publishing is a maintainer operation, not a pull-request workflow. See `docs/BUILDING.md`.
- For game-version compatibility work, follow `docs/GAME_UPDATES.md`: update the selected version profile and
  regenerate covered headers instead of editing generated headers directly. Review hand-maintained bindings
  too; a signature match alone does not establish compatibility.

## Adding or separating a feature

Start with the architecture map (`docs/ARCHITECTURE.md`) and the maintainability guide (`docs/MAINTAINABILITY.md`).
Keep policy, UI, and native contracts separate where existing boundaries allow it. Construction must not initialize
game classes; installation belongs on the required thread.

Production gameplay runs in compiled native/Java code. Retained research scripts use `pgs/runtime/bundles.json`; do
not reintroduce them as production runtime assets.

Name Python tests `test_*.py` and Node tests `*-test.cjs` so `tools/check.py` discovers them. Java tests need a
Python/build runner; document that mapping in the architecture page. Do not add standalone Java tests that CI never
runs. Prefer tests through a module API. Avoid mass reformatting alongside behavioral changes.
