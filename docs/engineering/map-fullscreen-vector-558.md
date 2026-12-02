# PGS World Map — tasks #118 / #558

## Implemented candidate
- Native Android map occupies the entire safe dialog viewport. Top search/layer controls and right tools float above it; explicit movement actions stay in the bottom panel. Extra controls and S2 filters scroll and collapse. Preserve current account settings, nearby-only coverage, GPX, selection, confirmation and OSM attribution.
- Classic raster mode remains selectable. Interim PGS light/dark raster palettes use a draw-time ColorMatrix on tiles only (including parent fallback), no new PNGs or tile downloads. This is NOT a MapLibre/vector implementation or visual-parity claim.
- Existing original assets remain fallback. Native sprite work depends on #537 / PR #145; exact web markers may not be present in Unity.

## Vector migration design (not implemented in APK)
1. Audit a permitted vector tile source and schema (e.g. OpenMapTiles-compatible OSM data), coverage, availability, attribution, caching, cost and privacy. Do not use unlicensed Google tiles or private map endpoints. OSM public raster tiles remain fallback; no bulk prefetch.
2. Evaluate a pinned MapLibre Native Android release in an isolated preview, including Java dependencies, Android resources, AAR JNI libraries for arm64-v8a, min SDK, licensing, build fingerprints and offline tests. Current PGS build uses direct javac/D8/AAPT, not Gradle: APK, root payload, preview, signing and split packaging all need explicit integration. Measure real compressed size and startup/RAM/GPU before adoption; do not assume zero growth.
3. Render vector fills/lines/labels with a PGS style: pale green land/park, cyan water, muted green roads, blue-gray labels; dark navy/teal variant. Keep label contrast and independent marker colors. Use validated source-layer names and fonts, not fictitious provider URLs.
4. Define a renderer boundary for viewport, projection, tap, pan, zoom, selection, POI/S2/route overlays, lifecycle and theme. Preserve stable coordinates and the current projection behavior; vector and fallback should use the same data inputs and account-scoped preferences. Do not silently replace movement/confirmation policy.
5. Integrate original verified sprites through #537, procedural marker frames and tier badges. Validate form/gender/shiny/tier identity, missing assets, cache budgets and source provenance. Do not invent remote POIs or events: #555/#557 cover authorized data acquisition separately.
6. Acceptance: compare screenshot supplied by owner (full screen with floating search, layers, favorites/GPX, location and zoom), official-map screenshots, and both themes; run portrait/landscape, narrow screen, cutout, accessibility, gestures, account switch, close/reopen, GPX import/export and cancellation tests. Verify POI hit testing, attribution, no accidental movement and no duplicate asset files. Record CI and device evidence before merge/release.

No release APK or physical homologation is asserted by this candidate.
