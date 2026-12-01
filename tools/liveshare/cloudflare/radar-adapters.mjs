// Offline adapters for operator-approved external radar schemas (PokeList v1.3.18, RDM/Atlas, Golbat/Aegis)
// and strict conversion boundary to the compact Hundo Sniper list (/hundos.json).
// Never performs network calls, never trusts provider shiny flags globally, and never admits unverified IVs into Hundos.

import {mergeRadar} from './radar-policy.mjs';

const num = v => typeof v === 'number' ? v : (typeof v === 'string' && /^-?(?:\d+(?:\.\d*)?|\.\d+)$/.test(v.trim()) ? Number(v.trim()) : NaN);
const safeInt = v => {
  const n = num(v);
  return Number.isSafeInteger(n) ? n : null;
};

// Provider payloads vary between Unix seconds and milliseconds; convert unambiguously or fail closed.
export function toUnixSeconds(raw) {
  const n = num(raw);
  if (!Number.isFinite(n) || n <= 0) return null;
  if (n >= 1_000_000_000 && n < 10_000_000_000) return Math.floor(n);
  if (n >= 1_000_000_000_000 && n < 10_000_000_000_000) return Math.floor(n / 1000);
  return null;
}

function cleanId(raw) {
  if (typeof raw !== 'string' && !Number.isSafeInteger(raw)) return null;
  const s = String(raw).trim();
  return /^[a-zA-Z0-9_.:-]{1,128}$/.test(s) ? s : null;
}

function gameEncounterId(raw) {
  if (typeof raw !== 'string' && !Number.isSafeInteger(raw)) return null;
  const s = String(raw).trim();
  if (!/^(?:-?\d{1,20}|0x[0-9a-f]{1,16})$/i.test(s)) return null;
  try {
    const n = BigInt(s);
    if (!n || n < -(1n << 63n) || n >= (1n << 64n)) return null;
    return BigInt.asUintN(64, n).toString();
  } catch {
    return null;
  }
}

function parseIvTriple(atk, def, sta) {
  const a = safeInt(atk), d = safeInt(def), s = safeInt(sta);
  if (a === null || d === null || s === null) return undefined;
  if (a < 0 || a > 15 || d < 0 || d > 15 || s < 0 || s > 15) return undefined;
  return [a, d, s];
}

function rocketCategoryFromCode(code, explicitLeader = false) {
  const s = String(code ?? '').trim().toLowerCase();
  if (!s) return null;
  if (s === '44' || s === 'giovanni') return {category: 'giovanni', characterId: 'giovanni'};
  if (s === 'kecleon' || s === '99') return {category: 'kecleon', characterId: 'kecleon'};
  if (explicitLeader || s === '41' || s === '42' || s === '43' || s === 'cliff' || s === 'arlo' || s === 'sierra') {
    const leaderMap = {'41': 'cliff', '42': 'arlo', '43': 'sierra'};
    return {category: 'leader', characterId: leaderMap[s] || s};
  }
  return {category: 'grunt', characterId: s.replace(/[^a-z0-9_.:-]/g, '_')};
}

/**
 * Normalizes a PokeList v1.3.18 (`api.v2.php`) JSON payload.
 * Preserves the distinction between a valid empty response (`ok:true, empty:true`) and malformed data (`ok:false`).
 */
export function fromPokeListPayload(payload, {source, now, approvedSources} = {}) {
  if (!payload || typeof payload !== 'object' || Array.isArray(payload) || !Array.isArray(payload.pokemons)) {
    return {ok: false, error: 'invalid_pokelist_payload', empty: false, items: [], discarded: 0};
  }
  const kind = typeof payload.type === 'string' ? payload.type.trim().toLowerCase() : 'pokemon';
  if (!['pokemon', 'raid', 'quest', 'rocket', 'rocket_leader'].includes(kind)) {
    return {ok: false, error: 'unsupported_pokelist_type', empty: false, items: [], discarded: 0};
  }
  if (payload.pokemons.length === 0) {
    return {ok: true, empty: true, items: [], discarded: 0};
  }
  const candidates = [];
  for (const row of payload.pokemons) {
    if (!row || typeof row !== 'object') continue;
    const id = cleanId(row.id);
    const lat = num(row.latitude), lon = num(row.longitude);
    const expiresAt = toUnixSeconds(row.endTime);
    const startSec = toUnixSeconds(row.startTime);
    const observedAt = startSec !== null && startSec <= now + 30 ? Math.max(now - 86400, startSec) : now;
    if (!id || expiresAt === null) continue;
    // Provider `shiny` flags are intentionally ignored: shiny state is trainer-specific.
    if (kind === 'pokemon') {
      const dex = safeInt(row.number);
      const form = safeInt(row.form);
      const cp = safeInt(row.cp);
      const lvl = num(row.level);
      const iv = parseIvTriple(row.attack, row.defense, row.hp);
      const enc = gameEncounterId(row.id);
      const rec = {
        kind: 'spawn',
        id: enc || id,
        source,
        observedAt,
        expiresAt,
        lat,
        lon,
        dex,
        precision: enc ? 'encounter' : 'spot'
      };
      if (form !== null && form >= 0) rec.form = form;
      if (iv !== undefined) rec.iv = iv;
      if (cp !== null && cp >= 10) rec.cp = cp;
      if (Number.isFinite(lvl) && lvl >= 1 && lvl <= 55 && Number.isInteger(lvl * 2)) rec.level = lvl;
      candidates.push(rec);
    } else if (kind === 'raid') {
      const bossDex = safeInt(row.number);
      const tier = safeInt(row.level);
      const startsAt = startSec;
      if (tier === null || startsAt === null) continue;
      const phase = startsAt > now ? 'egg' : 'boss';
      candidates.push({
        kind: 'raid',
        id,
        source,
        observedAt: Math.min(observedAt, now),
        expiresAt,
        lat,
        lon,
        gymId: cleanId(row.gym_id) || id,
        phase,
        startsAt,
        tier,
        bossDex: phase === 'boss' ? bossDex : null
      });
    } else if (kind === 'quest') {
      const rewardDex = safeInt(row.number);
      if (rewardDex !== null && rewardDex >= 1) {
        candidates.push({
          kind: 'quest',
          id,
          source,
          observedAt,
          expiresAt,
          lat,
          lon,
          stopId: cleanId(row.stop_id) || id,
          rewardType: 'pokemon',
          rewardDex,
          rewardForm: safeInt(row.form) ?? undefined
        });
      }
    } else if (kind === 'rocket' || kind === 'rocket_leader') {
      const rocketInfo = rocketCategoryFromCode(row.rocket_type ?? row.rocket, kind === 'rocket_leader');
      if (!rocketInfo) continue;
      const dex = safeInt(row.number);
      candidates.push({
        kind: 'rocket',
        id,
        source,
        observedAt,
        expiresAt,
        lat,
        lon,
        stopId: cleanId(row.stop_id) || id,
        category: rocketInfo.category,
        characterId: rocketInfo.characterId,
        ...(dex !== null && dex >= 1 && dex <= 1025 ? {lineupDex: [dex]} : {})
      });
    }
  }
  const items = mergeRadar(candidates, {now, approvedSources});
  return {
    ok: true,
    empty: items.length === 0,
    items,
    discarded: Math.max(0, payload.pokemons.length - items.length)
  };
}

/**
 * Normalizes payloads from an operator-owned or explicitly authorized RDM (Atlas) / Golbat (Aegis) instance.
 */
export function fromRdmGolbatPayload(payload, {source, now, approvedSources} = {}) {
  if (!payload || typeof payload !== 'object' || Array.isArray(payload)) {
    return {ok: false, error: 'invalid_scanner_payload', items: [], discarded: 0};
  }
  const candidates = [];
  let rawCount = 0;

  if (Array.isArray(payload.pokemons)) {
    for (const p of payload.pokemons) {
      rawCount++;
      if (!p || typeof p !== 'object') continue;
      const enc = gameEncounterId(p.encounter_id ?? p.id);
      const fallbackId = cleanId(p.id ?? p.spawn_id);
      if (!enc && !fallbackId) continue;
      const observedAt = toUnixSeconds(p.updated ?? p.first_seen_timestamp) ?? now;
      const expiresAt = toUnixSeconds(p.expire_timestamp);
      const dex = safeInt(p.pokemon_id);
      const form = safeInt(p.form);
      const cp = safeInt(p.cp);
      const lvl = num(p.level);
      const iv = parseIvTriple(p.atk_iv, p.def_iv, p.sta_iv);
      const rec = {
        kind: 'spawn',
        id: enc || fallbackId,
        source,
        observedAt,
        expiresAt,
        lat: num(p.lat),
        lon: num(p.lon),
        dex,
        precision: enc && p.expire_timestamp_verified === true ? 'encounter' : 'spot'
      };
      if (form !== null && form >= 0) rec.form = form;
      if (iv !== undefined) rec.iv = iv;
      if (cp !== null && cp >= 10) rec.cp = cp;
      if (Number.isFinite(lvl) && lvl >= 1 && lvl <= 55 && Number.isInteger(lvl * 2)) rec.level = lvl;
      candidates.push(rec);
    }
  }

  if (Array.isArray(payload.gyms)) {
    for (const g of payload.gyms) {
      rawCount++;
      if (!g || typeof g !== 'object') continue;
      const gymId = cleanId(g.id ?? g.gym_id);
      const startsAt = toUnixSeconds(g.raid_battle_timestamp);
      const expiresAt = toUnixSeconds(g.raid_end_timestamp);
      const tier = safeInt(g.raid_level);
      if (!gymId || startsAt === null || expiresAt === null || tier === null) continue;
      const observedAt = toUnixSeconds(g.updated) ?? now;
      const bossDex = safeInt(g.raid_pokemon_id);
      const phase = startsAt > now ? 'egg' : 'boss';
      candidates.push({
        kind: 'raid',
        id: `raid:${gymId}:${startsAt}`,
        source,
        observedAt,
        expiresAt,
        lat: num(g.lat),
        lon: num(g.lon),
        gymId,
        phase,
        startsAt,
        tier,
        bossDex: phase === 'boss' && bossDex && bossDex > 0 ? bossDex : null
      });
    }
  }

  if (Array.isArray(payload.pokestops)) {
    for (const s of payload.pokestops) {
      if (!s || typeof s !== 'object') continue;
      const stopId = cleanId(s.id ?? s.pokestop_id);
      const lat = num(s.lat), lon = num(s.lon);
      const observedAt = toUnixSeconds(s.updated) ?? now;
      if (!stopId) { rawCount++; continue; }

      const invasions = Array.isArray(s.invasions) ? s.invasions
        : (s.incident_expire_timestamp ? [{incident_expire_timestamp: s.incident_expire_timestamp, grunt_type: s.grunt_type}] : []);
      for (const inv of invasions) {
        rawCount++;
        const expiresAt = toUnixSeconds(inv?.incident_expire_timestamp);
        const info = rocketCategoryFromCode(inv?.grunt_type);
        if (expiresAt === null || !info) continue;
        candidates.push({
          kind: 'rocket',
          id: `inv:${stopId}:${expiresAt}`,
          source,
          observedAt,
          expiresAt,
          lat,
          lon,
          stopId,
          category: info.category,
          characterId: info.characterId
        });
      }

      const quests = Array.isArray(s.quests) ? s.quests
        : (s.quest_expire_timestamp ? [s] : []);
      for (const q of quests) {
        rawCount++;
        const expiresAt = toUnixSeconds(q?.quest_expire_timestamp ?? s.quest_expire_timestamp);
        if (expiresAt === null) continue;
        const rewardDex = safeInt(q?.quest_pokemon_id);
        const itemId = safeInt(q?.quest_item_id);
        const amount = safeInt(q?.quest_reward_amount) ?? 1;
        if (rewardDex !== null && rewardDex > 0) {
          candidates.push({
            kind: 'quest',
            id: `quest:${stopId}:${expiresAt}`,
            source,
            observedAt,
            expiresAt,
            lat,
            lon,
            stopId,
            rewardType: 'pokemon',
            rewardDex
          });
        } else if (itemId !== null && itemId > 0) {
          candidates.push({
            kind: 'quest',
            id: `quest:${stopId}:${expiresAt}`,
            source,
            observedAt,
            expiresAt,
            lat,
            lon,
            stopId,
            rewardType: 'item',
            itemId,
            amount
          });
        }
      }
    }
  }

  if (Array.isArray(payload.stations)) {
    for (const st of payload.stations) {
      rawCount++;
      if (!st || typeof st !== 'object') continue;
      const spotId = cleanId(st.id ?? st.station_id);
      const startsAt = toUnixSeconds(st.battle_start ?? st.start_time);
      const expiresAt = toUnixSeconds(st.battle_end ?? st.end_time);
      const battleLevel = safeInt(st.battle_level);
      const bossDex = safeInt(st.battle_pokemon_id);
      const observedAt = toUnixSeconds(st.updated) ?? now;
      if (!spotId || startsAt === null || expiresAt === null || battleLevel === null) continue;
      const phase = startsAt > now ? 'upcoming' : 'active';
      candidates.push({
        kind: 'power_spot',
        id: `max:${spotId}:${startsAt}`,
        source,
        observedAt,
        expiresAt,
        lat: num(st.lat),
        lon: num(st.lon),
        spotId,
        phase,
        startsAt,
        battleLevel,
        bossDex: phase === 'active' && bossDex && bossDex > 0 ? bossDex : null,
        gmax: Boolean(st.is_gigantamax ?? (battleLevel === 6))
      });
    }
  }

  const items = mergeRadar(candidates, {now, approvedSources});
  return {
    ok: true,
    items,
    discarded: Math.max(0, rawCount - items.length)
  };
}

/**
 * Strict conversion boundary from normalized radar records into compact `/hundos.json` rows.
 * Only `spawn` records with verified `[15, 15, 15]` IVs and >= 60 s remaining are admitted.
 */
export async function toVerifiedHundoRows(records, {nowMs, approvedSources} = {}) {
  if (!Array.isArray(records) || !Number.isSafeInteger(nowMs) || nowMs <= 0 || !(approvedSources instanceof Set)) {
    throw new Error('invalid_hundo_conversion_input');
  }
  const hundos = [];
  const spots = [];
  const seen = new Set();
  // Revalidate the entire record at the export boundary; upstream normalization is not proof of authorization.
  for (const r of mergeRadar(records, {now: Math.floor(nowMs / 1000), approvedSources})) {
    if (r.kind !== 'spawn') continue;
    if (!Array.isArray(r.iv) || r.iv.length !== 3 || r.iv[0] !== 15 || r.iv[1] !== 15 || r.iv[2] !== 15) continue;
    const expiresMs = r.expiresAt * 1000;
    if (!Number.isSafeInteger(expiresMs) || expiresMs < nowMs + 60_000) continue;
    const form = Number.isSafeInteger(r.form) && r.form >= 0 ? r.form : 0;
    if (!Number.isSafeInteger(r.cp) || r.cp < 10 || r.cp > 10000) continue;
    if (typeof r.level !== 'number' || !Number.isFinite(r.level) || r.level < 1 || r.level > 35 || !Number.isInteger(r.level * 2)) continue;
    const cp = r.cp, level = r.level;
    if (r.precision === 'encounter') {
      const enc = gameEncounterId(r.id);
      if (!enc || seen.has(enc)) continue;
      seen.add(enc);
      hundos.push([enc, r.dex, form, r.lat, r.lon, expiresMs, cp, level]);
    } else if (r.precision === 'spot') {
      const seed = `${r.source}:${r.id}:${r.dex}:${form}:${r.lat.toFixed(5)}:${r.lon.toFixed(5)}:${Math.floor(expiresMs / 60000)}`;
      const digest = new Uint8Array(await crypto.subtle.digest('SHA-1', new TextEncoder().encode(seed)));
      const key = 's' + Array.from(digest.slice(0, 8), b => b.toString(16).padStart(2, '0')).join('');
      if (seen.has(key)) continue;
      seen.add(key);
      spots.push([key, r.dex, form, r.lat, r.lon, expiresMs, cp, level]);
    }
  }
  return {v: 1, fetched_ms: nowMs, coordinate_precision: 'exact', hundos, spots};
}
