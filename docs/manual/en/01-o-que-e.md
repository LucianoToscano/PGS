# Section 1 — What PGS is

- **Owner:** Luciano Toscano
- **Last reviewed:** 2026-12-06
- **Source(s):** `README.md`, `README.pt-BR.md`, `docs/PGS_WIKI_INDEX.md`, PGS Master File (Google Drive, summary — see "Master File and Central" below)

## What PGS is

**PGS — Pokémon GO Spoofers** is an independent Android project with location controls, a joystick, maps, and companion tools for Pokémon GO. The installed app is called **Pokémon GO** and uses the package `com.nianticlabs.pokemongo`; PGS is the layer of controls and tools on top of the base game, not a game of its own.

Features (as listed in the repository README):

- Location controls, joystick, coordinates, maps, GPX routes, and cooldown estimates.
- Session statistics, encounter counter, IV display, catching, and transfer options.
- PokéStop, item, gift, buddy, and battle helpers.
- Pokémon maps and feeds, optional automation, and navigation utilities.
- Settings search, light/dark themes, saved preferences, and **12 language choices** (system language + 11 languages).

The detailed guides for each feature (about 30 guides — map, catching, VGP+, Mateo, routes, gifts, among others) live on the project website, not in `.md` files in the repository. The manual references them in Section 8; it does not copy them, so as not to create a second copy that diverges.

## What PGS is not

- **It is not the game.** PGS depends on one specific Pokémon GO version as its base game (see Section 0 and Section 3). Changing the base game requires a verified port; a newer game version does not automatically work with PGS.
- **It is not affiliated with the game's publisher.** PGS is an independent project. Pokémon GO and its assets are not covered by the project's MIT license.
- **It does not guarantee server-side outcomes or freedom from account restrictions.** Experimental features depend on the game version and the environment. Constant teleporting, for example, raises the risk of an account warning or ban — the CHANGELOG itself recommends using an alt account for the Shundo Sniper.
- **It is not a replacement for the upstream project.** PGS is built on upstream work (jpitty03/PGRazor) and keeps compatibility with its controls, native libraries, Java/JNI symbols, and saved preference keys, so that updates preserve user data.

## Related projects

| Project / piece | Relationship to PGS |
|---|---|
| **jpitty03/PGRazor (upstream)** | The code base from which PGS derives its controls. Upstream integrations are tracked by version (v0.3.9, v0.3.10, v0.3.11 and later) and by inclusion lots — see Section 11. |
| **PGBR** | An earlier project, being migrated into PGS (see Master File, below). |
| **PokeSearch** | An earlier project, being migrated into PGS. |
| **PvPPokeGo** | An earlier project, being migrated into PGS. |
| **BDPG** | The PGS central data library (see below). It does not live in the repository: it lives in Drive, with its own manifest and master map. |
| **PGS Central** | The task-tracking and homologation system, outside the repository (see below). |

PGBR, PGSharp, and PGS must not modify one another: each existing installation on the device must be preserved. The signing policy (Section 4) explicitly forbids modifying other installed applications.

## Master File and Central — 1-page summary

> **This is a summary. The Master File was not copied into the repository.** The canonical source is the external document "Arquivo Mestre PGS.md" on Google Drive (modified 2026-12-03). If this summary and the Master File diverge, the Master File applies — and the summary must be corrected, not the other way around.

- **External link (Google Drive):** `https://drive.google.com/file/d/1aevHU4NLUb_GBcwyK7bWHQFXr259F92d/view` ("Arquivo Mestre PGS.md").
- **What the Master File records:** the public version as the reference, the internal candidate in homologation, the **BDPG** central data library, and the migration plan for PGBR, PokeSearch, and PvPPokeGo into PGS.
- **BDPG:** the PGS universal data library, with a manifest (revisions r5–r8) and about 1,475 records. The library's master map (a 16 MB file in Drive) is the source of the data; the repository has no mentions of BDPG in its `.md` files. At the time of the Master File, functional integration of the BDPG manifest into Android was still pending.
- **PGS Central:** task tracking and homologation live in Central (`https://pgs-central.appwrite.network/`), with 565 tasks recorded in the Master File. In the repository, Central appears only as cited task numbers (e.g. #529, #575, #576, #578, #320) and in a single audit file (`docs/pt-BR/central/auditoria-2026-12-02.md`). The state of each task lives in Central, not in the repo — the manual does not duplicate that state.
- **Official logos:** the originals are on Google Drive, not in the repository (`docs/PGS_OFFICIAL_LOGOS.md`).

## Where to go next

- Install or update: Section 2.
- Understand the version numbers: Section 3.
- Update and signing rules: Section 4.
- Features in detail: Section 8 (index of the website guides).
- Contribute: Section 13.
