# 12 — Risks, security, and legal

- **Owner:** Luciano Toscano
- **Last review:** 2026-12-06
- **Source(s):** `THIRD_PARTY.md`, `THIRD_PARTY_LICENSES.md`, `CONTRIBUTING.md`, `docs/PGS_BRANDING_AUDIT.md`, `CHANGELOG.md` (v0.2.2 warning), `~/workspace/pgs-p0/03-governanca/SECURITY.md` (prepared, not yet published)

> New section. There is no source to merge: no repository document covers
> risks, security, or vulnerability reporting (confirmed in the 2026-12-06
> inventory). The content below is factual and cautious; it asserts no
> guarantees that do not exist.

## Usage risks

### Game account ban

PGS changes game behavior (teleport, automatic catching, location spoofing). Use can lead to a warning, suspension,
or ban of the Pokémon GO account, at Niantic's decision. The upstream changelog itself warns, about the Shundo
Sniper, that its constant teleporting "raises the risk of an account warning or ban, so use an alt account".

There is no guarantee of account safety, and no way for the project to guarantee an account will not be punished.
Anyone using PGS accepts that risk. Prudence already recorded in the project: do not use the main account for
constant-teleport features, and never claim in any channel that use is "safe" or "undetectable".

### Takedown and redistribution of the modified APK

PGS is distributed as a modified Pokémon GO APK, with package `com.nianticlabs.pokemongo`. The game's code, art,
names, and assets belong to their respective rights holders (Niantic / The Pokémon Company). The PGS MIT license
covers **only the original PGS code** — not the game, not its assets, and not the third-party components listed in
`THIRD_PARTY.md`.

Practical consequences:

- The project may receive takedown requests for the game, assets, or trademarks; there is no guarantee
  releases stay available.
- Do not redistribute the modified APK through your own channels or present it as an official product. The
  only official downloads are the releases of the `LucianoToscano/PGS` repository (see the manual's
  installation section).
- Do not change the package, signing certificate, or updater origin: they are the identity that distinguishes
  the PGS APK from other builds.

## Private vulnerability reporting

**There is no `SECURITY.md` in the repository** (confirmed 2026-12-06). A `SECURITY.md` was **prepared** in P0, at
`~/workspace/pgs-p0/03-governanca/SECURITY.md`, and has **not yet been published** in the repo. Until it is
published, the rules it proposes apply:

1. **GitHub Security Advisory (preferred):**
`https://github.com/LucianoToscano/PGS/security/advisories/new` — the report stays visible only to maintainers
until fixed.
2. **PGS Discord:** `https://discord.gg/SdwU4VnfW` — private message to a
maintainer; no technical details in a public channel.

**Do not open a public issue or PR, and do not publish vulnerability details.**

> **There is no published security email.** Until the owner defines an
> official address, use only the channels above. Do not invent or use
> third-party addresses.

### What to include in the report

- A description of the issue and what an attacker could achieve;
- The affected PGS version (e.g. v0.0.19) and game version, if relevant;
- Minimal reproduction steps, without exposing anyone else's data;
- Estimated impact and, if you have one, a suggested fix.

### What happens next

Maintainers acknowledge receipt, assess the impact, and prepare a fix privately. Public disclosure (if any) happens
only after the fix is available, with credit to the reporter if they want it.

### Scope

The policy covers the code and workflows in this repository (Android app, tooling in `pgs/` and `tools/`, website
in `website/`, workflows in `.github/workflows/`). It does not cover third-party accounts, game servers, or
external services.

## What NEVER to publish

- Signing keys, secrets, credentials, or tokens;
- Private logs, account data, or coordinates (yours or anyone else's);
- Proof of concept, exploit code, or technical details of a vulnerability before a fix;
- Anyone's personal data;
- Game APKs or assets.

The source artifact builder fails if generated/private files are Git-visible. The exclusion rules in
`tools/source_bundle.py` are preventive and do not replace sensitive-content review before commits.

## Third-party licenses

See `THIRD_PARTY.md` and `THIRD_PARTY_LICENSES.md`. Summary of components with their own licenses: Dobby
(Apache-2.0), React/React DOM/Scheduler (MIT, website), Frida Gadget 17.24.2 (fetched on demand, not committed),
frida-java-bridge (LGPL-2.0 WITH WxWindows-exception-3.1), LSPlant and DexBuilder (LGPL-3.0), parallel-hashmap
(Apache-2.0), XZ Embedded (0BSD), dexlib2 (BSD-3-Clause), Guava/failureaccess (Apache-2.0), JSR-305 (BSD-3-Clause),
PvPoke (MIT), sprites from PokeAPI/sprites and icons/names from PokeMiners/pogo_assets (game art, outside the PGS
MIT).

## Device homologation (E5)

Physical homologation (E5) is **pending**, and there is **no matrix** of feature × tested on device / mock-only.
The "pending" status is recorded in the release notes (e.g. v0.0.19) and must not be read as approval.
