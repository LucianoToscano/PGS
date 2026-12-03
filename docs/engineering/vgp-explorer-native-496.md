# Explorer Gadget visual parity — task #496, phase 1
03/12/2026. Scope: exact original game appearance as default, future optional customization, no new graphics bundled. Existing VGP controls and engine behavior are preserved. This phase replaces only the base device art when the live source is proven; do not describe it as full visual parity.

## Static evidence from original 0.439.0 ARM64
Read-only inspection of the original APKM from BDPG (SHA-256 c6d3c04c38ca2f2446957633b4fee8c93dcc9cebdbbaddc9cb9651722ef8f54f). Metadata v39 SHA-256 7463b16e774d8e3f8316b8e5b0142d5a5839cbd5688427766bbc67ce6f105986; ELF SHA-256 5d1c398ae58becffe204cd470b51fb4277f439acac897f7aeb80c0b481f33ed5. Positive control EggListAdapter.CreateView token 0x06002fff matched. Original Addressables catalog contains 4592 internal IDs and the unchanged remote bundle softsfida_assets_all_32943f3448a4a412c88fe59f533ced97.bundle. Exact logical keys in the catalog: softsfida_device_map, softSfida_ON, softSfida_OFF, softSfida_PAUSE, softSfida_ERROR, softSfida_timerCircle, softSfida_SwitchWarn, softSfida_WARN. The remote bundle pixels were not extracted.

- Niantic.Holoholo.UI.SoftSfidaMapButton.get_CurrentIconSprite() -> UnityEngine.Sprite, token 0x0600c9cd; interface ISoftSfidaMapButton equivalent 0x0600c9c9.
- SoftSfidaMapButton.get_IsVisible() -> Boolean, 0x0600c9d1. Serialized fields icon/background/badge -> UnityEngine.UI.Image, iconImages/badgeImages -> AssetReferenceSprite[], circlePulseParticles -> ParticleSystem. These are separate visual components, not evidence of their state indexing.
- UnityEngine.Object.FindObjectsOfType(System.Type) -> UnityEngine.Object[], 0x060016c2; get_name() -> String, 0x0600169e; op_Implicit(Object) -> Boolean, 0x06001699. All signatures resolved from exact metadata/ELF. No hardcoded method offsets.
- Source: https://drive.google.com/file/d/1j41Gc4XC17np85iPppwr9QpGf6cdbWsz/view ; supplied recordings 132946, 133142, 133437 on 03/12/2026.

## Phase 1 implementation
Optional native-artwork mailbox kind 14 only. Read unique active, visible, exact class; check Unity object liveness and exact Sprite/name (softsfida_device_map) before copying rectangular readable pixels through the existing bounded owner-thread snapshot bridge. Borrowed native assets are never released, no direct Addressables request, no gameplay method or native button click. No new PNG, PSD or bundle. A null/mismatch/unreadable/packed unsupported sprite fails closed; preserve prior control and fallback, never claim native parity for fallback. The Android VgpToggle uses the exact snapshot first, with original geometry and click logic intact. Existing snapshot session/cache semantics apply. No identity is inferred from current native device activation.

## Sequential remaining gates
1. Confirm the real device sprite in-game (including both VGP modes), native getter/name and readable pixels; compare exact sprite at equal scale, theme, session and screen transitions.
2. Match the original circular background and icon sizing/position using verified visual source, not a new drawing. Keep only one control after safe visibility/ownership and restoration are proven.
3. Match activation particles and badge for on/off/pause; drive visuals only from actual VGP state, not native gameplay.
4. Identify original pink capture/spin marker and effects; verify target lifetime, timing and outcome. No invented keys or animation timings.
5. Compare recordings on device, including map/menu transitions, physical accessory, joystick, reconnect and fallbacks. Then consider customization. No merge/release/physical approval before evidence; current official APK stays unchanged.

Source tests cover typed keys, identity acceptance/rejection and fail-closed mailbox behavior. Native game rendering and runtime asset availability are unverified; do not certify the feature yet.
