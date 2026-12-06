# Appendix D — Tools and backends

- **Owner:** Luciano Toscano
- **Last review:** 2026-12-06
- **Source(s):** `tools/hundo-feed/README.md`, `tools/hundo-feed/cloudflare/README.md`, `tools/liveshare/cloudflare/README.md`, `docs/PGS_AUTO_BACKUP.md`, `docs/PGS_AUTO_SYNC.md`, `docs/PGS_UPSTREAM_V0310.md`



## Hundo feed — collector (`tools/hundo-feed/`)

Publishes the existing PGS `v:1` JSON format. Switching providers or map
coverage requires only a server update; the APK and the public feed URL
stay the same.

- **Server configuration:** install `hundo_feed.py` at
  `/opt/hundo-feed/hundo_feed.py`; configure `/etc/hundo-feed.env` from the
  example, preserving `HUNDO_OUT`; use `HUNDO_PROVIDER=pogocoordinates`
  and `POGO_TOKEN` set to the bearer value without the prefix. Keep the env
  mode 600. Restart with `systemctl restart hundo-feed`.
- **Merged sources:** `HUNDO_SOURCES` (e.g. `pogocoordinates,citymaps`)
  runs several sources in one process, each with its own interval and
  back-off, so a long cooldown from one provider never stalls the others.
  After every round the collector publishes the merged list: `hundos` holds
  one row per encounter ID (earlier sources win a duplicate), and `spots`
  holds spawns from sources without encounter IDs.
- **Exact mode (production):** `POGO_COORDINATE_MODE=exact` uses eight
  large worldwide lookup regions and `/reveal/{code}` for exact coordinates.
  The approximate-marker rollout caused repeated misses on the Pixel (a
  target with over 26 minutes left had its marker 329.5 m from its revealed
  location); production returned to exact mode. Output labels the list with
  `coordinate_precision=exact`.
- **Map mode (diagnostic):** `POGO_COORDINATE_MODE=map` collects
  approximate marker coordinates (`apx_lat`, `apx_long`) into a separate
  `map_candidates` diagnostic list, excluded from `hundos`. Live comparisons
  measured offsets of roughly 149 to 475 metres. Existing PGS builds ignore
  `map_candidates`. A regression test prevents approximate markers from
  re-entering `hundos`.
- **VIP:** the supplied VIP membership table lists 500 map results per
  lookup and a High coordinate-reveal allowance **with no documented numeric
  quota**; 1,500 exact-coordinate targets remain unverified. A 50-reveal
  trial at one-second spacing hit HTTP 429 after 28 successful reveals. The
  deployed setting is 25 new exact reveals per 120-second cycle, spaced two
  seconds apart. These are local collector settings, not documented provider
  quotas; 429 cooldowns still apply and long-term sustainable throughput is
  not established.
- **Legacy provider:** `HUNDO_PROVIDER=livepokemap` keeps the original
  collector; restoring that configuration does not establish the provider is
  healthy — the former production account returned HTTP 403.
- **Verification:** `python3 -B -m unittest discover -s tools/hundo-feed
  -p 'test_*.py'`. Tests use fixtures, without network requests or
  credentials. Live deployment evidence and cleanup receipts belong in
  internal artifacts, not public release notes.

## LiveShare — private backend v1 (`tools/liveshare/cloudflare/`, task 523)

Independent implementation from the public interface of the upstream v0.3.10
client (commit `dbb0be05…`). **It is not the original server's private
code.** No external calls and no data import.

- **Contract:** `POST /v1/register` (random id and secret, `display_name`,
  `interval_s=15`; requires `LIVE_ENABLED=true`, an individually distributed
  enrollment credential `X-PGS-Enrollment`, and per-scope consent; at least
  one scope must be authorized; an original install without explicit consent
  is not accepted); `POST /v1/events` (Bearer secret, up to 100 events;
  accepts `pos`, `catch`, and `bye`; keeps only the last position, not the
  trajectory); `PATCH /v1/me` (optional nickname); `DELETE /v1/me` (revokes
  and deletes active data); `DELETE /v1/me/position` and
  `/v1/me/catches` (individual, irreversible revocation); `GET /v1/me`
  (private query, up to 100 recent catches); `GET /v1/admin/map` (separate
  `ADMIN_SECRET` Bearer, private map, max 500 recent positions/catches; no
  public panel); `GET /healthz`.
- **Privacy:** no physical location, game account, email, device identifier,
  or game token in the schema. The server cannot prove the virtual origin of
  coordinates: the PGS client must validate that. Nicknames must not contain
  personal data. IP is used transiently by the infrastructure to limit
  enrollments, not stored in D1 by the Worker. Positions stop being visible
  after 120 s; catches after seven days; physical cleanup in the five-minute
  cron; inactive installs expire in 30 days. HTTPS mandatory in production;
  tokens stored only as hashes; do not log bodies or headers.
- **Homologation (01/12/2026):** Worker `pgs-liveshare`, URL
  `https://pgs-liveshare.lucianotoscano.workers.dev`, deploy `338071ae…`,
  isolated database `pgs-liveshare-homolog`, migrations 0001–0003 applied.
  `LIVE_ENABLED=false` until client review and tests; no automatic deploy.
  Isolated runtime gate: 22/22 cases; closed HTTP smoke test: 9/9. The
  v0.0.10 candidate delivery (PR #116, release 464279713) set
  `LIVE_ENABLED=true` only for invite-restricted homologation with explicit
  consent; no valid invite was issued, no real records, database verified
  empty.
- **Android integration:** single menu "Compartilhamento no mapa ao vivo"
  in Accounts & backup (the separate "LiveShare PGS" entry was removed after
  homologation review). Explicit opt-in consent, off by default and per
  scope, PGS-only endpoint, no enrollment or transmission before consent, no
  physical location, revocation clears queues and does not re-send or
  re-register automatically. No fallback to Faustus Foundry. Limited
  self-enrollment stays closed by default in the versioned configuration.
  Automatic catches, in-app history, and end-to-end device homologation are
  still pending.
- **Private operator panel:** console at `GET /admin` (`admin-panel.mjs`),
  no external dependencies; the operator enters `ADMIN_SECRET` only in
  session memory to query the map and issue individual 10-minute invites.
  **Do not confuse controlled enrollment release with E5 homologation.**

## MapLibre preview (`tools/maplibre-preview/`)

Separate app `dev.pgs.map.preview` to evaluate real MapLibre Native without changing the package, signer, updater, code or game data. **It is not the official PGS build.** It requests no location, credentials or feed; it uses only public OpenFreeMap cartography and the explicitly selected coordinate. The network sees the viewed area. No bulk offline downloads.

- MapLibre Native 13.7.1 pinned, ARM64, AGP 8.13.2, Gradle 8.13; min SDK 28. Target 34 is provisional for this local preview, not a product decision. Do not tie these dependencies to the official build without measuring APK size, memory, resources, JNI, AndroidX conflicts and lifecycle.
- Own light/dark palettes; 15 vector layers; TileJSON source `https://tiles.openfreemap.org/planet`, Noto Sans glyphs. No teleport, real POI, automation, login, Unity integration, official icon or 1:1 claim.
- CI builds an independent **debug** preview APK and checks composition/bytes. The artifact must not enter the updater. A build does not prove rendering; on-device homologation (network/offline, zoom, rotation, background, attribution, memory) is still pending.
- Second stage: the `controls` module compiles the real classes from `pgs/src` (WorldMapDialog, MapPoiLayer, MapProjection, routes, sprites) into a separate test app `dev.pgs.vector.preview`, with an opt-in vector layer and a 3-reference-point check (3-pixel tolerance). PR #145 is integrated (shared PgsAssetManager); native sprite accuracy in-game still needs runtime validation. #558 is in progress.
## Auto-backup (`PGS AUTO BACKUP`)

Creates a temporary copy of the tracked source on main, using the exclusion
rules in `tools/source_bundle.py`. It takes no Secrets, modifies no
branches, and includes no Git history, APKs, or signing keys. The exclusion
rules are preventive and do not replace sensitive-content review before
commits.

- **Runs:** manually (Actions → PGS AUTO BACKUP → Run workflow → main) or
  weekly, Sundays at 11:43 UTC (08:43 in Fortaleza), enabled by default.
  Set `PGS_AUTO_BACKUP_ENABLED=false` to disable the schedule.
- **Files:** `PGS-source-tools.zip` (source and tools snapshot),
  `SHA256SUMS.txt` (hash verified before upload), and `SOURCE_COMMIT.txt`
  (exact snapshot commit). Verify on Linux with
  `sha256sum -c SHA256SUMS.txt`.
- **Retention:** the artifact stays available for 90 days (subject to the
  GitHub retention limit). The ZIP does not replace a full Git, credential,
  release, or external-storage backup. Do not restore over a working tree
  with local changes.

## Auto-sync (`PGS AUTO SYNC`)

Read-only upstream monitoring (see section 11): it queries the public
`refs/heads/main` reference of the origin repository in `NOTICE`, without
downloading or running code or APKs, without writing to the repository, and
without merging changes.

- **Runs:** manually (Actions → PGS AUTO SYNC → Run workflow) or daily at
  10:17 UTC (07:17 in Brasília/Fortaleza), enabled by default. Set
  `PGS_AUTO_SYNC_ENABLED=false` to disable the schedule.
- **Interpretation:** `unchanged` (SHA equal to the audited reference) or
  `review_required` (different SHA, needs review in an independent branch).
  Network failures and invalid references fail the job without inventing
  results. This monitor does not check Pokémon GO versions, does not
  integrate changes automatically, and does not publish artifacts.
- **Forks and branches:** the same schedule compares public branch
  references with the 27/11/2026 historical inventory (see Appendix B). No
  secret, paid API, or write permission is needed.
