# PGS Asset Manager — task #537

## Scope and current evidence (02/12/2026)

Use original game artwork when the corresponding runtime asset provider, identity and lifetime have been verified. Preserve PGS branding, user-supplied art and existing controls. This is an incremental implementation, not a claim of complete native artwork support.

| Surface | Current source | Phase 1 |
| --- | --- | --- |
| Egg preview | Unity IPokemonAssetManager.RequestSprite | Preserve working implementation |
| Quest preview | Unity IPokemonAssetManager.RequestSprite | Preserve exact reward identity and restoration |
| Berry picker and overlay | Packaged PNG by exact item ID | Shared Android cache |
| Inventory discard | Text and exact item ID | Add available berry artwork only; keep text for other items |
| Gym overlay | Packaged custom gym and berry art | Shared Android cache; preserve sampling |
| Live and Pogo feeds | Packaged species and map PNG | Shared Android cache; retain existing feed state checks |
| Other items, balls, potions, passes, incubators, types and rewards | Native provider not established | Discovery and device verification required |

## Architecture

Unity Sprite and Android Bitmap are different resource types. Never pass a managed pointer to the Java UI or retain unmanaged pointers across owner-thread/session boundaries. The existing egg and research features have separate runtime request/lifetime logic; do not change them until equivalent device tests are available.

The Android fallback resolver reads only packaged resources via PgAssets, works with both patched APK and Root payload, keeps a shared 6 MiB LRU accounting budget, charges entries at least 4 KiB, and caches missing files without retry loops. Actual bitmaps still held by live views are not included in the cache's accounting. Root and APK entries and distinct sampling levels have separate keys. No external download, account data, or gameplay command is introduced. Existing asset licenses and notices remain unchanged.

The explicit Silver Pinap mapping is game item 708 to the historical filename berry-707.png. Unknown IDs have no artwork; never interpret the displayed name or treat 707 as a verified item ID. Packaged feed species art is base species only; no claim about form, gender or shiny.

## Native provider follow-up

- Find the actual inventory/item resource provider in the supported game's metadata and verify its method signatures and typed item identity. Do not invent a method name or use an unverified offset.
- Compare loaded item art to the game's inventory for multiple exact IDs. Confirm whether the asset is local or loaded asynchronously by the game's own asset service.
- Design a bounded, owner-thread-only native request adapter with cancellation/lifetime checks. Establish a safe pixel/bitmap bridge only if needed for Android menus; never call Unity from the Java UI thread.
- Cache by full visual identity (ID, form, costume, gender/shiny where applicable, asset version); never substitute a guessed variant. Keep packaged art or original text if native art is missing.
- Extend one surface at a time, preserving user customizations. Audit memory, transparency, aspect ratio, accessibility, recycling and session changes. No changes to inventory rules, automation, server state or personal data sharing.

## Acceptance

Run the repository source checks and the new offline JVM fixture. Test bitmap behavior on Android in both supported modes; compare exact item art against the original inventory. Verify no regressions in quests, egg previews, berry priorities, discard confirmation, feeds and gym overlay. Do not publish a signed APK or claim validation until applicable CI and physical acceptance gates are met.

## Continued audit (02/12/2026)

The shared Android resolver now covers the route overlay, route menu glyph, automation panel, map POI layer and VGP toggle in addition to the initial six consumers. Preserve per-view references for currently visible small map icons to avoid per-frame decoding or LRU churn. Map tiles and PGS branding are intentionally separate.

The tracked map-art provenance file confirms the existing free raid pass artwork (Item_1401.png, packaged as auto-raid.png); native auto_raid_policy.h independently identifies item 1401. This exact mapping is now reused by the discard menu. Premium and remote tickets still have no verified packaged fallback in this branch. No additional proprietary graphics are bundled.

The BDPG audit of game 0.437.0 and its Addressables index contain 65 item-path references in the available themed CSV subset, including the paths for the basic, Great, Ultra, Master, Premier, Safari and Beast balls and distinct raid-ticket assets. They establish historical names, not a callable provider or the validity of keys in 0.439.0. Both Drive folders named ItemSprite contain an FBX, not managed declarations. The search for ItemAssetManager and a valid managed dump did not locate a provider. Do not resolve a service, invoke an overload or read texture pixels on a guessed ABI. Obtain the active metadata or instrument a verified runtime discovery point before enabling native Android item artwork.

Source evidence:
- https://drive.google.com/file/d/1Yb6L-0B04ZZ9nZZkj7uVPQdno0Li799b/view
- https://docs.google.com/document/d/14PsvEnchzsCjq1SBriuipm8ptthvF1zo1tZygtCxV7E/edit
- https://github.com/LucianoToscano/PGS/blob/main/pgs/assets/map-icons/provenance.json
- https://github.com/LucianoToscano/PGS/blob/main/pgs/native/auto_raid_policy.h

Remaining gate: verify native item provider and full Unity-to-Android image lifecycle on the supported game; do not claim native coverage from local fallback artwork. Device acceptance remains pending.

## Runtime discovery gate — research profile (02/12/2026)

The previous source-check run for f6dd181d46843f9f572ad3e8ee1c32c54fb2928f passed all five jobs (https://github.com/LucianoToscano/PGS/actions/runs/46837024442). This validates the packaged fallback changes, not a native provider.

Added the research-only assets profile to the existing opt-in IL2CPP survey. It reports candidate classes, method names, full parameter type names, return type and static/instance flag; no gameplay calls, hooks, texture reads, account data or managed object pointers. The diagnostic retains native ARM64/ELF validation, owned-thread attachment cleanup, missing-export failure, bounded retries and a four-second scan limit. It additionally limits inspected classes to 40,000, candidate classes to 64, inspected methods to 4,096 and signatures to 128. An empty/truncated result is not proof that no provider exists. All reported signatures are discovery leads, not permission to invoke them.

Use an authorized isolated native ARM64 research environment, not a production installation. Build the existing research runtime with `--research-runtime --il2cpp-survey --survey-profile assets` and inspect the local diagnostic events `asset-class`, `asset-method`, and `finished`. The flag does not install automatically. Production must remain compiled-only, without the research survey. The default diagnostic remains unchanged.

The previously audited 0.439.0 original is available in the BDPG as https://drive.google.com/file/d/1j41Gc4XC17np85iPppwr9QpGf6cdbWsz/view (169083658 bytes, metadata readback confirmed). Central record `auditorias/PGS_QUEST_CARD_METADADOS_04390_2026-12-01.md` documents the prior static extraction: global-metadata.dat v39 SHA-256 7463b16e774d8e3f8316b8e5b0142d5a5839cbd5688427766bbc67ce6f105986 and libil2cpp.so ARM64 SHA-256 5d1c398ae58becffe204cd470b51fb4277f439acac897f7aeb80c0b481f33ed5. Those are prior recorded hashes, not a fresh binary extraction. No actual runtime survey receipt exists yet. Use the static metadata and the research receipt together to establish exact provider method signatures, verify item ID-to-sprite identity and design the owner-thread bridge. The native item rendering step remains open.
