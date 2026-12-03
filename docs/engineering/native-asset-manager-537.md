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


## Approved native-first design policy — 02/12/2026

All game artwork uses the exact native provider as the first choice once its identity, supported version and lifetime are validated. The Android resolver first checks the verified session's immutable native pixel cache, then the existing packaged fallback, then a neutral glyph or text. A miss is not permission to use a guessed variant. PGS identity, logo, custom joystick, own controls and user-customized imagery always remain local and are never overwritten by game art. No wholesale PNG import, no remote image API, no deletion of working fallbacks until equivalent device acceptance. Preserve proportions, alpha, contrast, alignment and accessibility; no artwork may change item identity, reward, selection, count or gameplay action.

Implemented in this continuation: typed game-art categories, generation-bound native cache ingress, immutable ARGB snapshots (512 pixels per edge and 1 MiB per image), shared 6 MiB LRU budget, bounded RGBA-to-ARGB conversion with alpha and row orientation, late-session rejection, exact item/species/map identity, and fallback refresh for visible item/berry/map consumers. Inventory rows reserve a consistent 32 dp slot, showing a neutral bag glyph when no image is established; names and controls remain authoritative. PGS-owned/custom icons retain the packaged resolver. This Android ingress has no live producer yet; no native bridge or runtime method invocation is enabled by it. Actual models/animation remain Unity resources, not fake bitmap substitutes.

## Fresh static evidence, original 0.439.0 ARM64

The original 169083658-byte APKM was obtained directly from BDPG on this round. Independently recomputed:
- APKM SHA-256 c6d3c04c38ca2f2446957633b4fee8c93dcc9cebdbbaddc9cb9651722ef8f54f
- global-metadata.dat SHA-256 7463b16e774d8e3f8316b8e5b0142d5a5839cbd5688427766bbc67ce6f105986 (36050724 bytes, version 39)
- libil2cpp.so ARM64 SHA-256 5d1c398ae58becffe204cd470b51fb4277f439acac897f7aeb80c0b481f33ed5 (253950776 bytes)

All match the earlier audited build. Parsed type definitions (46715), methods and parameters; decoded generic type registration (154432 entries) using AArch64 relative relocations in the exact ELF. Positive control EggListAdapter.CreateView(int, PokemonProto) -> EggListItemView, token 0x06002fff, matched the previous verified declaration. Reproducible read-only tool: `tools/native_asset_metadata_0439.py`; executed against these actual extracted files, 17 target classes and 60 method signatures, no missing target classes. Generic return type index 19327 resolves to Niantic.Holoholo.AssetRequests.IAssetRequest`1<UnityEngine.Sprite> in the ELF, not an assumption. No game binaries or extracted images committed.

| Resource | Statically confirmed provider / method | Return / important constraints |
| --- | --- | --- |
| All item categories (balls, berries, potions, passes, incubators) | Niantic.Holoholo.Items.IItemSpriteLookup.GetSprite(Holoholo.Rpc.Item), token 0x06000494; GetCachedSprite(Item), 0x06000496; concrete ItemSpriteLookup.GetSprite(Item), 0x0600ffb4 | IAssetRequest<Sprite>; overload GetSprite(string) is distinct; validate exact enum ID, ownership and request release |
| Pokemon types | IItemSpriteLookup.GetTypeIconSprite(HoloPokemonType, Boolean bordered, Boolean noBackground), 0x0600049b | IAssetRequest<Sprite>; keep both style flags in identity |
| Item asset reference | IItemSpriteLookup.GetSpriteReference(Item), 0x0600049c | AssetReferenceSprite; not the loaded Sprite |
| Inventory validation | ItemInventoryItemWidget.get_Item(), 0x06002fcd; get_Icon(), 0x06002fd5; get_IconImage(), 0x06002fd6 | Item / Sprite / UI.Image; compare the exact ID and displayed sprite before trusting a provider |
| Egg | Niantic.Holoholo.Eggs.IEggAssetLookup.GetEggSprite(Single), 0x06002067; GetEggInIncubatorSprite(Single), 0x06002068 | IAssetRequest<Sprite>; distance and appearance are separate from incubator item ID |
| Buddy | Niantic.Holoholo.Buddy.IBuddyAssetManager.RequestBuddyEmotion(BuddyEmotionLevel), 0x060088a4; RequestBestBuddySprite(), 0x060088a1; RequestBuddySouvenirSprite(SouvenirTypeId), 0x060088a0 | IAssetRequest<Sprite>; use exact state; GetEmotionSpriteReference also available |
| Medal | Niantic.Holoholo.Badges.IBadgeService.RequestBadgeSprite(HoloBadgeType, Int32 rank, IAssetReleasor), 0x06000689 | IPromise<Sprite>; requires scoped releasor, not interchangeable with item request |
| Gym medal | Niantic.Holoholo.GymBadges.IGymBadgeService.SpriteForBadgeRank(GymBadgeType), 0x06006624 | UnityEngine.Sprite; distinguish medal rank from team |
| Quest icon | Niantic.Holoholo.NpcAssets.IQuestDialogueAssetManager.RequestQuestIconSprite(String), 0x06000ad5 | IAssetRequest<Sprite>; exact verified icon name only |
| Species / form | IPokemonAssetManager.RequestSprite(Int32, PokemonDisplayProto, Boolean, IAssetRequest<Sprite>), 0x060006e3 | IAssetRequest<Sprite>; existing egg and quest implementations remain unchanged |
| Models | IPokemonAssetManager.RequestModel(Int32, PokemonDisplayProto, Boolean, IAssetRequest<GameObject>), 0x060006e1 | IAssetRequest<GameObject>; Unity-only lifecycle |
| Adventure effect | IAdventureEffectService.GetBannerAsset(HoloPokemonMove), 0x0600bf22 | IAssetRequest<Sprite>; not proof of arbitrary VFX or animation control |

Further evidence: UnityEngine.Sprite.get_texture(), get_textureRect(), get_packed(), get_packingMode(), get_packingRotation(); Texture2D.get_isReadable() and exact GetPixels(Int32,Int32,Int32,Int32,Int32) -> Color[] (0x06000ef6). This establishes a candidate for bounded CPU-side cropped pixel readback only when the real texture is readable and packing, crop, identity, owner thread, alpha and orientation are proven. No guessed offsets, no whole-atlas dump, no forced GPU readback, no rendering on the Java thread. IAssetRequest<T>.get_Released() and Release() exist, but shared cached requests must not be globally released. Provider/consumer ownership must be established on the actual device.

The remaining gate is now narrower: confirm the statically established signatures at runtime and prove safe acquisition/release and the native-to-Android pixel producer, with separate device acceptance per category. Team art, general VFX and animation lifecycle are not fully mapped. The Java policy does not itself make a live Unity provider available. No physical device or emulator is connected in this environment.


## Follow-up after merge of #145 — exact native artwork identities
On 02/12/2026, PR #145 was confirmed merged; both final source-check runs 46940061840 and 46939311871 passed. This was source-level evidence, not a device receipt. This follow-up keeps the current main and other map/graphics branches intact.

A fresh read-only extraction of the original 0.439.0 APKM reconfirmed all three SHA-256 hashes above and the EggListAdapter positive control. Newly verified declarations:
- Niantic.Holoholo.Assets.IRaidAssetService.RequestRaidEggSprite(Holoholo.Rpc.RaidLevel) -> IAssetRequest<Sprite>, token 0x0600fd49. RequestRaidEggNotificationSprite(RaidLevel), 0x0600fd4a, is a distinct presentation. Use the raw local game snapshot level only when the enum-resolved tier is present; never infer a RaidLevel from a feed star count or translate an active raid into an egg.
- Niantic.Holoholo.MapPlaceDecoration.IMapPlaceDecorationSpriteMappingService.GetGymIconSprite(MapPlaceDecorationFilterMask), 0x060052b0, and GetPokestopIconSprite(MapPlaceDecorationFilterMask, Boolean), 0x060052b1, return IAssetRequest<Sprite>. These masks describe decoration states, not an interchangeable Team enum. No guessed team/mask mapping.
- IPokemonAssetManager.RequestModel(Int32, PokemonDisplayProto, Boolean, IAssetRequest<GameObject>), 0x060006e1, and RequestModel(String pokemonAddress), 0x060006e2. GeneratePokemonAddress(Int32, PokemonDisplayProto, Boolean), 0x060006e8, is a separate exact address resolver. A 3D instance requires a real Unity scene consumer and scoped ownership. Do not use a bitmap as evidence of model support.
- Niantic.Holoholo.Assets.Character.IPokemonAnimationService.RequestAndCacheCustomAttackAnimOverrideConfig(), 0x0600fe9d -> IReceipt. This is an attack override config loader, not a generic animation player. Do not invoke it merely to draw an Android icon.
- IRaidAssetService.RequestRaidVFXInstance(AssetReferenceGameObject), 0x0600fd54; RequestRaidBossAuraFx(Transform), 0x0600fd55; IBuddyAssetManager.RequestFoodMesh(Item), 0x0600889f; RequestBuddyGiftWrapModel(Transform), 0x060088a5; RequestBuddyGiftWrapFx(Transform), 0x060088a6: IAssetRequest<GameObject>. AdventureEffect.ApplyVfx(PlayerBonusType, IScope, Int32, Transform), 0x0600bf0c -> IPromise. These require the game's exact context; they are not Android image providers. Do not call activation, bonus, combat or automation methods for artwork.
- IBadgeAssetManager.RequestBadgeSprite(String address, Int32 rank), 0x060002b8 -> IAssetRequest<Sprite>; the existing route matches the metadata. Address must be supplied by an actual caller, not invented from the translated medal name.

Implemented in the follow-up: typed native raid egg route and local map consumer, exact name bytes in versioned artwork packets (old or mismatched packets fail closed), one-second bounded refresh opportunity for the inventory and berry views even without a successful publication, and native-first item icons in the Auto-Raid pass/berry controls and Buddy berry priority dialog. Existing labels, selection, permissions and fallback art are unchanged. No new APK build request or release is part of this work. Device-side readable texture availability, exact form/costume identity, 3D/animation/VFX scene consumers, map decoration states and per-surface runtime verification remain explicit gates.
