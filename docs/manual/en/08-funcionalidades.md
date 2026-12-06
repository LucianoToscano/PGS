# 08 — Features

- **Owner:** Luciano Toscano
- **Last reviewed:** 2026-12-06
- **Source(s):** `website/src/featureGuides.js` and `website/src/featureGuides.pt-BR.a–d.js` (canonical source of the guides); `website/src/content.en.js` and `website/src/content.pt-BR.js` (settings-group summaries); `docs/PGS_WIKI_INDEX.md`
- **Public reference version:** {{PGS_PUBLIC_VERSION}} · **Base game:** {{GAME_VERSION}}

## Rule for this section (phase 1)

This section is **only an index with a 1–2 line summary per guide**. The full guides live on the site, in `website/src/featureGuides.js` (EN) and `featureGuides.pt-BR.a–d.js` (PT-BR), and were **not copied** here: hand-copying would create a second copy that would diverge again. The canonical source remains `featureGuides*.js`. Generating `.md` files from the guides is **phase 2** (a generator from the site code).

Guides open on the site via `?guide=<id>` (e.g. `lucianotoscano.github.io/PGS/?guide=cooldown`). The wiki index (`docs/PGS_WIKI_INDEX.md`) also points to them by URL.

## Guide index

| Guide (`id`) | Summary |
|---|---|
| `location-joystick` | Camera-relative joystick, teleport, and idle walking; a tap on the game map walks, teleports, or does both with a double tap. |
| `world-map` | In-app world map: viewport, gestures, place search, nearby layers, and destination selection. |
| `hotspots-favorites` | 15 curated hotspots (14 + Ronton, Kiritimati, v0.3.13) and favorite places, each teleport with a cooldown estimate first. |
| `autowalk-gpx` | Autowalk over saved GPX routes: planning, execution, and route storage. |
| `in-game-routes` | In-game Routes: discovery, bounded runs, and rewards; separate from GPX and PokéStop Autowalk. |
| `mateo-gift-exchange` | Gift exchange with Mateo on Routes, under Go Plus, Stops & Items settings. |
| `cooldown` | Cooldown overlay and history: a local estimate, not a guarantee; records time since the last action. |
| `catching` | Catching: Quick Catch, throw rating (Nice/Great/Excellent), Always Curveball, Always Hit, and the experimental AR+ throw bonus. |
| `auto-throw` | Auto throw and Catch on Map: throws for you, with up to three berries in priority order. |
| `transfer-rules` | Transfer of new catches below 90% IV, with always-keep rules (shiny, legendary, event, costume, background, XXS, XXL, 0% IV) and Keep for PvP by league rank. |
| `virtual-go-plus` | Virtual Go Plus: catches nearby wild Pokémon with red balls only and spins stops; starts off and stops when the app is backgrounded. |
| `vgp-plus` | VGP+: ball, berry, throw, candy, and auto ball rules, catches incense Pokémon, and can spin nearby gym discs. |
| `gym-slotter` | Gym Slotter & Berry Feeder: takes gym slots and feeds berries in gyms. |
| `buddy-emotion` | Buddy Emotion Engine: builds buddy mood with snapshots, petting, and reserve-aware berry feeding. |
| `daily-incense-session` | Daily Incense Session: a manually started walk of up to 15 minutes, with Galarian bird detection that stops walking and VGP and alerts you to catch manually. |
| `remote-gym-feeding` | Remote Gym Feeding: one batch for gyms you defend, using surplus Nanab, Razz, and optional Pinap above your reserves. |
| `gift-batch` | Gift batch: sends and opens gifts with confirmed sent/opened counts and a Stop button. |
| `batch-evolution` | Mass Evolve: previews a tagged batch, then evolves each eligible Pokémon once without the cutscene; no automatic Lucky Egg. |
| `shundo-sniper` | Shundo Sniper (experimental): teleports to 100% IV Pokémon and checks each for shiny, holding a shiny until your cooldown ends. |
| `go-wild-safari` | Go Wild (November 2026): Safari Ball preferences, off by default, for Mighty Pokémon in VGP+ and Auto ball. |
| `event-boxes` | Event box opening: the Halloween 2026 box opener stays listed for when its boxes are on the map. |
| `inventory-cleanup` | Inventory cleanup: configured item caps and pausing of failed item requests. |
| `friend-gifts` | Friend gifts: opens and sends gifts, with optional stickers, and starts Send & Open Gifts. |
| `egg-incubation` | Egg incubation: auto-incubation with the unlimited incubator only, by shortest or longest distance. |
| `battles` | Battles: Team Rocket, gyms, raids, and Dynamax, each with its own attack options. |
| `auto-raid` | Auto-Raid: finds the nearest matching raid the game has loaded, travels there, waits for enough players, battles, and attempts the bonus catch; never uses Remote Raid Passes. |
| `smart-battling` | Smart Battling: fills your team with counters and swaps during gym and Rocket battles. |
| `smart-healing` | Smart Healing: uses the potion and revive mix that wastes the least. |
| `skip-cutscenes` | Skip cutscenes: Quick Catch and Mass Evolve skip the post-catch screens and the evolution cutscene. |
| `battery-local-time` | Battery and local time: local time display and the encounter counter in Location & Map settings. |
| `research` | Field research: auto-claim of completed field research, deletion of ticked tasks, and catching waiting research encounters without the encounter screen. |
| `hide-overlay` | Hide overlay: hides the PGS panel on the game screen. |
| `livepokemap-feeds` | LivePokeMap feeds: remote sightings from your own separate subscription, or PoGoCoordinates. |
| `settings-search` | Settings search: type in Search settings at the top of Settings to jump straight to any setting. |
| `settings-backup` | Settings backup: export/import of `PGS-settings.json` in the game's external files folder; copy the file elsewhere before uninstalling. |
| `pgs-root` | PGS Root: installer and Zygisk module for the official game — see section 09. **Not released** (see section 09). |
| `accounts` | Accounts: account switching with per-profile isolated namespaces, process restart, and identity verification — see section 05. |

## Coverage and gaps

- Total indexed: **37 guides**. The inventory count (~30 guides) was an earlier estimate; the 37 `ids` above are the phase-1 list.
- Not every feature has a guide: Shiny Scanner (experimental, checking shinies within 80 m without catching) and Spawn Booster (experimental, 80 m) are described in the site content (`content.en.js`) but have no `id` of their own in this list. If they gain a site guide, they enter here at the next review.
- Content divergences between the site guide and actual behavior (for example, the `pgs-root` guide saying "not released" while the site FAQ cites Root assets in v0.0.19) are recorded in the corresponding section (09), not resolved by this section.

### Pocket mode and quick menu

When pocket mode is enabled, covering the sensor for half a second opens a full-screen black window. Tap it or uncover the sensor to restore the display. Tapping keeps the display available until the sensor is uncovered. The game window retains its brightness and system bar settings. Device acceptance is pending.

The quick menu already offers **Send & Open Gifts** and **Catch only shinies**. Each entry can be hidden or reordered in Settings. Team Leader training polls for the result at most once per second.

### Berries, favorites and dailies

VGP+ accepts up to three standard berries in priority order and picks the first one in stock. Premium uses Golden Razz and Candy uses Pinap. With global settings enabled, Favorites follow the main account. Turning the option off restores each profile’s own list.

Daily Route waits up to five minutes for the map and allows 30 seconds for the route list once the map is visible. Team Leader training allows up to 45 seconds after the last attempt to start the battle. Gift limits appear in the batch status. Device acceptance and the full set of features at the real location are pending.
