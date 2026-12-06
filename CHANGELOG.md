# Changelog

## Unreleased — next PGS candidate

- Upstream v0.3.12 remainder, Lote 12A — Nearby complete (without the iFlowGo feed): Feeds > Nearby combines the game's loaded wild Pokémon, raids, Team GO Rocket invasions, Max Battles, gyms and PokéStops (read-only native snapshot every 1.5 s while the view is open, transport slot 30 / frame 28) with the LivePokeMap feed (sign-in required), nearest first, with per-kind filters and a minimum IV; the slim overlay tile drags, resizes, and walks or teleports on tap. Max Battles from the game appear without any external feed. The iFlowGo feed is not included: it sends the map location to a third-party service without a login, and no owner authorization exists for it (Lote 12 triage). Friend gifts settings gain the "Pin postcards for Vivillon medal" checkbox (already in the Send & Open Gifts dialog). Candidate only: full source/Android checks, review, device acceptance and signed delivery remain required.
- Upstream v0.3.14, Lote 10: VGP+ standard berry takes up to 3 berries in order and uses the first one in stock, with Premium and Candy rules keeping their own berry; Favorites become global when Global settings are on (the main account's list, moved to the next main account if it is deleted) while per-account isolation is preserved otherwise; EZ Dailies waits longer for slow battle loading (party screen up to 45 s, adaptive battle pacing) and waits up to 5 minutes for the map before walking a Route; gift batches skip postcards the game refuses to pin (pinning stops after 3 consecutive refusals) and Battle until defeated logs game error dialogs and re-enters the same gym up to twice; with Location spoofing off the game uses the real position — VGP+, catching, battle, healing and gym features stay on, while walking, teleporting, Routes and the travelling automations are gated off and their entries are dimmed. Device fixes expire after 30 s, latitude/longitude components only pair within the same 1 s window, and the fix is discarded when the location mode changes, the app backgrounds or accounts quiesce. Interface catalogs: 11 new messages across all eleven catalogs (1571 → 1582 each) — the 6 new Lote 10 messages, 4 delete-dialog fragments and the shared-favorites note. Candidate only: full source/Android checks, review, device acceptance (including E5) and signed delivery remain required; the 0.441.0 game-base candidate (#243) is still unverified.
- Upstream v0.3.12 remainder, Lote 12B — scene cache / performance: one shared map-scene cache (`pgs_scene_cache`, weak header + 139-line implementation) replaces the per-feature full-scene searches in ~30 native files, with graceful fallback to the plain search when the cache is not linked; the unsorted FindObjectsByType search is preferred when the game has it, stops and gyms share one base-class search in MapPOI, and at most one heavy scene search runs per frame (claim/pulse); opt-in per-frame timing (`pgs_pulse_perf`, off by default — `adb shell setprop debug.pgs.perf 1`, read with `adb logcat -s PGSPref`) reports frame pacing and time per native host over 5 s windows. The 16 KB page-size link flag was already present. No behaviour change beyond time spent; device validation pending. Candidate only: full source/Android checks, review, device acceptance and signed delivery remain required.

- Upstream v0.3.13 remainder, Lote 9: proximity pocket mode — full-screen black dialog that hides the status and navigation bars, 500 ms debounce, tap or focus loss restores the screen, no wake lock, toggle in Settings > Display & Performance > Battery usage; Skip Cutscenes now also skips the XP award screen; route-gift Mateo encounters can pin/unpin Vivillon postcards and can start an encounter from a gym without opening the gym, with the Mateo exchange window extended to 225 s; EZ Dailies training now caches scene search results instead of re-scanning every frame. The upstream scene cache and its adoption are in Lote 12B (see above). Complete Nearby is in Lote 12A (see above); Live map sharing of encounters remains pending from the earlier triage. Candidate only: full source/Android checks, review, device acceptance and signed delivery remain required.

- Upstream v0.3.12 remainder, Lote 8 (Central #576, #575): sync location across accounts — every account can use the main account's spoofed location while keeping its own saved location for when sync is off; Campfire side-by-side install keeps its shared-login permission under the PGS name; the joystick stays visible under game toasts (quest progress, item rewards, gym badges) and a new `joystick-visibility` log line records why it leaves the map; Nearby contributes only its dependency-free view rules (`nearby_policy`, 34 host checks) — the snapshot reader and map UI are in Lote 12A (see above) and the iFlowGo feed is not included. LivePokeMap refresh pacing, settings-backup Global rules, Trainer Privacy (instead of upstream conceal username) and the run-log picker were verified already present or equivalent and not duplicated. Candidate only: full source/Android checks, review, device acceptance and signed delivery remain required.

- Upstream v0.3.11 candidate integration (Central #529, PR #144): EZ Button Dailies with account-isolated history; background-only catching and independent shiny/high-IV rules; reorderable quick menu with gift shortcut preserved; clipboard coordinate prefill; favorites local time; map GPX progress and start choices; Rocket dialog and team fixes; conditional live Root updates. 52 interface messages added across all eleven catalogs. Candidate only: full source/Android checks, review, device acceptance and signed delivery remain required.

- Export integrity (Central #314): settings and GPX exports are read back and checked by SHA-256 and size; local Root exports stage a verified sibling before atomic replacement. Provider and device acceptance pending.

- Session statistics (Central #301): require a verified account, isolate each profile, preserve incompatible stored values and retry pending saves; an unsuccessful durable save stops account switching without deleting data. Device validation pending.

- World map: the layer filters can be collapsed and reopened alongside search without resetting selected layers or hiding nearby-data status (Central #233). Android visual verification remains pending.

## PGS v0.0.7 — published, 2026-11-30

- Upstream v0.3.9 integrated: Auto Max, PokéStop Tour, VGP+ count triggers, joystick lock, friendship Lucky Egg, IV background, encounter counter, recovery and grouped automation updates.
- Source checks and complete signed Root/non-root build passed; final public Android code 2026111611, original draft 2026111610 archived unchanged.
- Localization PRs #97/#98 included in the published APK; 11 catalogs, 1428 messages each.
- Owner screenshots and confirmation on 2026-11-30 demonstrate the in-app download from v0.0.6 and successful opening of PGS v0.0.7. Updater acceptance is complete. Separate login, individual gameplay features, native-language visual review and Root device tests are not independently verified. Original signed-build receipts remain unchanged.
- [Release notes](docs/releases/v0.0.7.md).

## Unreleased — second audit

- Auto-Raid rewards no longer advance behind a covering GUI. When the player closes the prompt, the normal flow may resume; a bounded timeout explains the blockage. The Lucky Egg dialog's exact game class and an automatic decline remain unverified.
- Avoid duplicate reward actions in the same tick and repeated final reward confirmation; preserve the session's existing revocation and spending rules.
- Bound managed map-readiness probes to the existing discovery cadence; a new map obstruction gets its own bounded wait instead of inheriting the elapsed scan time.
- Cutscene skip restores the reward screen when a covering GUI takes input. Regression fixtures cover the guarded paths; no physical-device or FPS validation claimed.

## PGS v0.0.6 — 2026-11-28

- Hundo feed refresh interval set to 60 seconds; corrected external references and added Worker regression tests.
- Improved permanent build, upstream monitoring and 90-day source backup retention; hardened pinned Maven downloads.
- Published signed non-root APK (Android versionCode `2026111609`), Root installer and module, with verification receipts and checksums.
- Owner screenshots confirm the in-app update from v0.0.5 and preservation of session/settings. All nine first-audit follow-ups accepted by the owner; five functional/Root items lack separate detailed test logs.
- [Full bilingual release notes](https://github.com/LucianoToscano/PGS/releases/tag/v0.0.6).

## PGS v0.0.5 — 2026-11-28

- Recompiled and signed full Android APK, retaining the existing package and signing certificate; versionCode `2026111608`.
- Configured the PGS hundo feed and enabled Google browser login in the build.
- Installation and app opening confirmed by the project owner; Google sign-in and in-app update remain unverified.
- Stable GitHub release for the existing in-app updater.

## PGS v0.0.2 (candidata — testes físicos pendentes)

- Identidade PGS aplicada aos controles Java, notificações, feeds e catálogos traduzidos sem alterar dados salvos ou a logo e joystick do jogo.
- Ferramenta de anúncios Discord isolada dos canais e credenciais PGS; não há doações PGS direcionadas ao projeto original.
- Atualização incremental do APK completo com assinatura permanente, package `com.nianticlabs.pokemongo` e `versionCode=2026111605`; histórico do projeto-base preservado.

## Unreleased — PGS (versão 0.3)

### New features

- **PGS languages:** Added a global interface-language selector with System, German, English, Spanish, French, Brazilian Portuguese, Russian, Italian, Traditional Chinese, Dutch, Thai and Korean. Menus, fixed choices, accessibility labels and dialogs use bundled offline catalogs. The selection is included in explicit backups and takes effect after restarting the game. Settings search matches both translated and English names.
- **Joystick direction lock:** Hold the centre for 1.5 seconds, drag and release to keep moving. Hold the padlock for half a second to stop. Hiding the joystick, leaving the map or losing its camera releases the lock.
- **Gift shortcut:** Open Send & Open Gifts directly from the quick menu. The shortcut can be hidden independently and opening it does not start a batch.
- **LivePokeMap refresh:** Choose a Shundo Sniper refresh interval from 30 seconds to 10 minutes, with a five-minute default. The LivePokeMap screen under Feeds no longer refreshes by itself while its **Global** radius is selected; tap Refresh instead. Shundo Sniper is not affected.

### Improvements & fixes

- **VGP+ IV rules:** Wild catches use the encounter's populated IVs when selecting premium balls and berries.
- **Owned IV display:** The line stays above the details screen when opened over the Pokédex, and CP/level refresh after power-up without reopening the screen.
- **Real location:** VGP+ can receive a valid real GPS fix through the active game provider when spoofing is off, including devices where the framework getter hook is not called.
- **LivePokeMap limits:** Server refresh floors and Retry-After survive timing variation, interval changes, settings imports and stopping/restarting the sniper. Cancelled requests do not publish stale results.
- **Settings backup:** Global radius and the new refresh/menu options export and import correctly.
- **Buddy feeding:** A missing response no longer leaves feeding stuck after the same buddy is observed fed. Uncertain requests are not repeated or counted as confirmed successes.
- **Silver Pinap:** Corrected its item selection and migrated legacy manual-catch and buddy preferences while preserving berry priority.

## v0.2.5

[Full release notes](docs/releases/v0.2.5.md)

### Improvements & fixes

- More useful diagnostics for failed hooks, account readiness waits and VGP+ readiness, with clearer startup failure reasons and background/resume tracking.
- Logs include phone manufacturer/model, Android version
- Reduced repetitive logging and retained key startup diagnostics when logs rotate.

## v0.2.4

[Full release notes](docs/releases/v0.2.4.md)

### New features

- **Local time:** optional draggable clock in General Settings showing the time at your spoofed location.
- **Gym battles:** new "Battle until defeated" toggle to repeat full rounds from the same gym screen, with Smart healing between rounds when enabled for after battle. Uses your existing battle settings; off by default.
- **Evolve before transferring:** evolve new catches once or through all available stages before transferring. Use your current transfer rules or a separate species list; keep protections still apply.
- **Smart battling:** picks counters for the Pokémon you are fighting. It builds your team before gym, raid, and Rocket grunt battles, and swaps to your best counter during gym and Rocket battles. Off by default.

### Improvements & fixes

- Auto incubate dismisses the Eggs page opened after a hatch.
- Adventure Sync prompts are dismissed...hopefully.
- Skip cutscenes fixes
- During Dyndmax battles, Max energy orbs are automatically grabbed.
- Updated to latest game version (0.435.2)
- UI and performance updates

## v0.2.3

[Full release notes](docs/releases/v0.2.3.md)

### New features

- **Battery usage:** lower resolution, 20 FPS cap, or fewer effects (General Settings).
- **Throw variety:** random throw ratings from the ones you pick, under Throws and in VGP+. Off by default.
- **VGP+ catch-only list:** VGP+ catches only the species you choose.
- **Shundo Sniper black screen:** tap Dark on its card; tap the screen to return.

### Improvements & fixes

- Smart healing: new "Always heal fully" item choice.
- Shundo Sniper: starts sooner, moves on faster when its target doesn't appear, and shows missed checks.
- Transfer on catch: new "Keep 0% IV (0/0/0)" option.
- Gym Slotter and Berry Feeder: placing a defender now comes before feeding.
- World map tiles load faster.
- More cutscene skips.

## v0.2.2

[Full release notes](docs/releases/v0.2.2.md)

### New features

- **Skip cutscenes:** Off by default; turn it on under Settings > General Settings.
- **Smart healing:** Heals damaged Pokémon after battles, periodically, or both, choosing the mix of potions (and optionally revives) that wastes the least, so a Pokémon missing 5 HP gets a Potion, not a Max Potion. Choose the HP threshold (below 25%, 50% or 75%, or any HP missing) under Settings > Team Rocket, Gyms, Raids & Dynamax.
- **Shundo Sniper (experimental):** Teleports to 100% IV Pokémon from the PGS 100% IV feed (no sign-in needed, you're welcome you greedy bastards), LivePokeMap and PoGoCoordinates, checks each one in the background for shiny and catches only shinies. A shiny found during a cooldown is held until the cooldown ends, then caught. Open it from Automation. Its constant teleporting raises the risk of an account warning or ban, so use an alt account.

### Improvements & fixes

- Team GO Rocket battles: while any Rocket automation option is on, the next Pokémon is picked automatically when one faints.
- Location & overlays is renamed General Settings.
- Team Rocket settings now sit with gyms, raids and Dynamax under Team Rocket, Gyms, Raids & Dynamax.
- World map: PokéStops invaded by Team GO Rocket show darkened with a red R.
- Skip cutscenes also closes the "You're going too fast" warning.
- Teleports and walking could stop moving you on the map until the game was restarted, after the game switched between its location services; your position now keeps updating.
- Research: a selected task whose deletion fails is tried again after 30 seconds and then after 2 minutes, instead of staying in your task list until the game restarts.

## v0.2.1

[Full release notes](docs/releases/v0.2.1.md)

- **Catch chance:** Manual encounters show each ball's chance to catch, from the server's catch rate for that encounter with your berry, throw rating and curveball applied. The server's rate already includes your type medal bonus. Turn it off under Settings > Throws.
- **Auto ball:** Optionally picks the cheapest Poké, Great or Ultra Ball that reaches your target chance when a manual encounter opens and after each escape. A ball you pick by hand is kept until the next escape, and it never uses a Master Ball. Turn it on under Settings > Throws.
- **VGP+ auto ball:** VGP+ can also pick the cheapest Poké, Great or Ultra Ball that reaches your target chance for each throw, using the server's catch rate with your VGP+ berry, throw rating and curveball. It replaces the standard ball; the shiny, IV and CP/level Ultra Ball rules still apply, and it never uses a Master Ball. Turn it on under Virtual Go Plus > VGP+.
- **IV display:** Encounter and Pokémon stats screen IVs show on a light panel like the storage list. On the Pokémon stats screen the panel sits just above the name, in front of the Pokémon. Under Settings > Location & overlays > IV Display, each screen (Encounter, Pokémon stats screen, Pokémon storage list) has one button that cycles Off, Lv · IV · 15/14/12, Lv · IV and Lv · 15/14/12, and the storage list can now show the level too.
- **PvP keep:** Auto-transfer can keep catches with good PvP IVs, with a separate rank for Great League (default top 50), Ultra League (default top 10) and Master League (off by default), counting the Pokémon and anything it evolves into when that species is in PvPoke's top 150 for the league. Set it under Transfer on catch.
- **PvP IV display:** A new PvP format for the encounter, Pokémon stats screen and storage list IVs adds a second row with each league's crest and rank: the IV rank in Great and Ultra League, and the species' PvPoke rank in Master League.
- **PoGoCoordinates feed:** Feeds now asks which service to open: LivePokeMap or PoGoCoordinates. PoGoCoordinates searches Pokémon, raids, quests, weather, Rocket and power spots by IV, level, PvP rank and more, with Discord sign-in for higher result limits or guest use. Each service keeps its own sign-in.
- **VGP incense catches:** Virtual GO Plus and VGP+ now catch Pokémon attracted by your incense, not only wild spawns, with the same VGP+ rules, auto ball and transfer settings.
- **LivePokeMap PvP search:** A new PvP only filter lists just Pokémon ranked within your max rank in the leagues you tick, for example Great League top 50, ignoring the IV, level and size filters. Feed rows show any top-100 Great, Ultra or Little Cup rank.
- LivePokeMap's My Shinies tab and its filter are removed, since LivePokeMap no longer offers My Shinies.
- The quick menu and draggable overlays stay inside the screen, clear of the notch and navigation bar.

## v0.2.0

[Full release notes](docs/releases/v0.2.0.md)

- **Research:** Auto-claims completed field research, auto-deletes the field research tasks you select from a list grouped into Item, Encounter and Event, and can catch waiting field research encounters without the encounter screen, applying your transfer rules. Open it from the quick menu.
- **Hide overlay:** A new quick menu entry makes the game look stock after a confirmation: it hides every PGS button, status bar and message, plus the in-game IV text. Tap the screen with three fingers at once to show them again.
- **Storage list IVs:** Shows each Pokémon's IVs under its CP in the Pokémon storage list, as attack/defense/HP, a percentage, or both, colored like the encounter IV overlay. All IV display settings (inventory, encounter and storage list) are now together under Settings > Location & overlays > IV Display.
- **Encounter IVs:** The encounter IV overlay now also shows on field research reward encounters, not only wild spawns.
- **Always Hit:** Now also works when catching after a Max Battle.
- **AR+ throw bonus:** Wild catches now get the AR+ catch bonus.
- **GPX routes:** Starting a GPX route in Autowalk now asks where to begin: from the closest point on the route, from the beginning, or by teleporting to the beginning.
- **Copy coordinates:** The World map has Copy my location and Copy pin location buttons, which center the map on that spot and copy its coordinates. The quick menu Teleport dialog shows your current coordinates with Copy and Favorite buttons; Favorite saves the spot to Favorites under a name you choose.
- Menu options and buttons now look like buttons, with an outline and space between neighbouring buttons.
