// Offline boundary for authorized radar sources; never imports private capture telemetry.
const id = v => typeof v === 'string' && /^[a-zA-Z0-9_.:-]{1,128}$/.test(v);
const number = (v, lo, hi) => typeof v === 'number' && Number.isFinite(v) && v >= lo && v <= hi;
const integer = (v, lo, hi) => Number.isInteger(v) && number(v, lo, hi);
const fields = (v, names) => v && typeof v === 'object' && !Array.isArray(v) && Object.keys(v).every(k => names.includes(k));
const COMMON = ['kind','id','source','observedAt','expiresAt','lat','lon'];
const round = v => Math.round(v * 1e6) / 1e6;

// Canonical timestamps are Unix seconds. A source adapter must convert units explicitly.
// An approved source is configured by the operator, not asserted by a remote payload.
export function normalizeRadar(record, {now, approvedSources} = {}) {
  if (!record || typeof record !== 'object' || Array.isArray(record) || !integer(now, 1, Number.MAX_SAFE_INTEGER) || !(approvedSources instanceof Set)) return null;
  if (!id(record.id) || !id(record.source) || !approvedSources.has(record.source)) return null;
  if (!integer(record.observedAt, now - 86400, now + 30) || !integer(record.expiresAt, now + 60, now + 86400) || record.expiresAt <= record.observedAt) return null;
  if (!number(record.lat, -90, 90) || !number(record.lon, -180, 180) || (round(record.lat) === 0 && round(record.lon) === 0)) return null;
  const base = {kind:record.kind, id:record.id, source:record.source, observedAt:record.observedAt, expiresAt:record.expiresAt, lat:round(record.lat), lon:round(record.lon)};
  if (record.kind === 'spawn') {
    if (!fields(record,[...COMMON,'dex','form','iv','precision']) || !integer(record.dex,1,1025) || !['encounter','spot'].includes(record.precision)) return null;
    if (record.form !== undefined && !integer(record.form,0,65535)) return null;
    if (record.iv !== undefined && (!Array.isArray(record.iv) || record.iv.length !== 3 || !record.iv.every(v => integer(v,0,15)))) return null;
    return {...base,dex:record.dex,form:record.form ?? null,iv:record.iv ? [...record.iv] : null,precision:record.precision};
  }
  if (record.kind === 'raid') {
    if (!fields(record,[...COMMON,'gymId','phase','startsAt','tier','bossDex']) || !id(record.gymId) || !['egg','boss'].includes(record.phase) || !integer(record.startsAt,now-86400,record.expiresAt-1) || !integer(record.tier,1,20)) return null;
    if (record.phase === 'egg' && (record.startsAt <= now || (record.bossDex !== undefined && record.bossDex !== null))) return null;
    if (record.phase === 'boss' && (!integer(record.bossDex,1,1025) || record.startsAt > now)) return null;
    return {...base,gymId:record.gymId,phase:record.phase,startsAt:record.startsAt,tier:record.tier,bossDex:record.phase === 'boss' ? record.bossDex : null};
  }
  // Catch records, private activity, personal shiny flags and unsupported categories stay out.
  return null;
}

// Only deduplicate stable identifiers within a source; never silently merge distinct providers.
export function mergeRadar(records, options) {
  const found = new Map();
  for (const record of records) {
    const item = normalizeRadar(record, options);
    if (!item) continue;
    const key = JSON.stringify([item.source,item.kind,item.id]);
    if (!found.has(key) || found.get(key).observedAt < item.observedAt) found.set(key,item);
  }
  return [...found.values()].sort((a,b) => a.expiresAt-b.expiresAt);
}
