// Offline boundary for authorized radar sources; never imports private capture telemetry.
const id = v => typeof v === 'string' && /^[a-zA-Z0-9_.:-]{1,128}$/.test(v);
const plainText = (v, max = 160) => typeof v === 'string' && v.length >= 1 && v.length <= max && !/[\x00-\x1f\x7f]/.test(v);
const number = (v, lo, hi) => typeof v === 'number' && Number.isFinite(v) && v >= lo && v <= hi;
const integer = (v, lo, hi) => Number.isInteger(v) && number(v, lo, hi);
// Array.every skips holes; require each index to be present before canonicalizing.
const denseIntegers = (v, min, max, lo, hi) => {
  if (!Array.isArray(v) || v.length < min || v.length > max) return false;
  for (let i = 0; i < v.length; i++) {
    if (!Object.prototype.hasOwnProperty.call(v, i) || !integer(v[i], lo, hi)) return false;
  }
  return true;
};
const fields = (v, names) => v && typeof v === 'object' && !Array.isArray(v) && Object.keys(v).every(k => names.includes(k));
const COMMON = ['kind','id','source','observedAt','expiresAt','lat','lon'];
const QUEST_REWARDS = new Set(['pokemon','item','stardust','mega_energy','candy','pokecoin']);
const ROCKET_CATEGORIES = new Set(['grunt','leader','giovanni','kecleon']);
const round = v => Math.round(v * 1e6) / 1e6;

// Canonical timestamps are Unix seconds. A source adapter must convert units explicitly.
// An approved source is configured by the operator, not asserted by a remote payload.
export function normalizeRadar(record, {now, approvedSources} = {}) {
  if (!record || typeof record !== 'object' || Array.isArray(record) || !integer(now, 1, Number.MAX_SAFE_INTEGER) || !(approvedSources instanceof Set)) return null;
  if (!id(record.id) || !id(record.source) || !approvedSources.has(record.source)) return null;
  const maxHorizon = record.kind === 'power_spot' ? 3 * 86400 : 86400;
  if (!integer(record.observedAt, now - maxHorizon, now + 30) || !integer(record.expiresAt, now + 60, now + maxHorizon) || record.expiresAt <= record.observedAt) return null;
  if (!number(record.lat, -90, 90) || !number(record.lon, -180, 180) || (round(record.lat) === 0 && round(record.lon) === 0)) return null;
  const base = {kind:record.kind, id:record.id, source:record.source, observedAt:record.observedAt, expiresAt:record.expiresAt, lat:round(record.lat), lon:round(record.lon)};
  if (record.kind === 'spawn') {
    if (!fields(record,[...COMMON,'dex','form','iv','precision','cp','level']) || !integer(record.dex,1,1025) || !['encounter','spot'].includes(record.precision)) return null;
    if (record.form !== undefined && record.form !== null && !integer(record.form,0,65535)) return null;
    if (record.iv !== undefined && record.iv !== null && !denseIntegers(record.iv,3,3,0,15)) return null;
    if (record.cp !== undefined && record.cp !== null && !integer(record.cp,10,10000)) return null;
    if (record.level !== undefined && record.level !== null && (!number(record.level,1,55) || !Number.isInteger(record.level * 2))) return null;
    const out = {...base,dex:record.dex,form:record.form ?? null,iv:record.iv ? [...record.iv] : null,precision:record.precision};
    if (record.cp !== undefined) out.cp = record.cp;
    if (record.level !== undefined) out.level = record.level;
    return out;
  }
  if (record.kind === 'raid') {
    if (!fields(record,[...COMMON,'gymId','phase','startsAt','tier','bossDex','bossForm']) || !id(record.gymId) || !['egg','boss'].includes(record.phase) || !integer(record.startsAt,now-86400,record.expiresAt-1) || !integer(record.tier,1,20)) return null;
    if (record.bossForm !== undefined && record.bossForm !== null && !integer(record.bossForm,0,65535)) return null;
    if (record.phase === 'egg' && (record.startsAt <= now || (record.bossDex !== undefined && record.bossDex !== null))) return null;
    if (record.phase === 'boss' && (!integer(record.bossDex,1,1025) || record.startsAt > now)) return null;
    const out = {...base,gymId:record.gymId,phase:record.phase,startsAt:record.startsAt,tier:record.tier,bossDex:record.phase === 'boss' ? record.bossDex : null};
    if (record.bossForm !== undefined) out.bossForm = record.phase === 'boss' ? (record.bossForm ?? null) : null;
    return out;
  }
  if (record.kind === 'quest') {
    if (!fields(record,[...COMMON,'stopId','rewardType','rewardDex','rewardForm','itemId','amount','task']) || !id(record.stopId) || !QUEST_REWARDS.has(record.rewardType)) return null;
    if (record.task !== undefined && record.task !== null && !plainText(record.task,160)) return null;
    const rt = record.rewardType;
    if (rt === 'pokemon') {
      if (!integer(record.rewardDex,1,1025) || (record.rewardForm !== undefined && record.rewardForm !== null && !integer(record.rewardForm,0,65535))) return null;
      return {...base,stopId:record.stopId,rewardType:rt,rewardDex:record.rewardDex,rewardForm:record.rewardForm ?? null,itemId:null,amount:1,task:record.task ?? null};
    }
    if (rt === 'item') {
      if (!integer(record.itemId,1,65535) || !integer(record.amount,1,10000)) return null;
      return {...base,stopId:record.stopId,rewardType:rt,rewardDex:null,rewardForm:null,itemId:record.itemId,amount:record.amount,task:record.task ?? null};
    }
    if (rt === 'mega_energy' || rt === 'candy') {
      if (!integer(record.rewardDex,1,1025) || !integer(record.amount,1,10000)) return null;
      return {...base,stopId:record.stopId,rewardType:rt,rewardDex:record.rewardDex,rewardForm:null,itemId:null,amount:record.amount,task:record.task ?? null};
    }
    if (!integer(record.amount,1,1000000)) return null;
    return {...base,stopId:record.stopId,rewardType:rt,rewardDex:null,rewardForm:null,itemId:null,amount:record.amount,task:record.task ?? null};
  }
  if (record.kind === 'rocket') {
    if (!fields(record,[...COMMON,'stopId','category','characterId','lineupDex']) || !id(record.stopId) || !ROCKET_CATEGORIES.has(record.category) || !id(record.characterId)) return null;
    if (record.lineupDex !== undefined && record.lineupDex !== null && !denseIntegers(record.lineupDex,1,3,1,1025)) return null;
    return {...base,stopId:record.stopId,category:record.category,characterId:record.characterId,lineupDex:record.lineupDex ? [...record.lineupDex] : null};
  }
  if (record.kind === 'power_spot') {
    if (!fields(record,[...COMMON,'spotId','phase','startsAt','battleLevel','bossDex','gmax']) || !id(record.spotId) || !['upcoming','active'].includes(record.phase) || !integer(record.battleLevel,1,6) || !integer(record.startsAt,now-3*86400,record.expiresAt-1)) return null;
    if (record.gmax !== undefined && typeof record.gmax !== 'boolean') return null;
    if (record.phase === 'upcoming' && (record.startsAt <= now || (record.bossDex !== undefined && record.bossDex !== null))) return null;
    if (record.phase === 'active' && (!integer(record.bossDex,1,1025) || record.startsAt > now)) return null;
    return {...base,spotId:record.spotId,phase:record.phase,startsAt:record.startsAt,battleLevel:record.battleLevel,bossDex:record.phase === 'active' ? record.bossDex : null,gmax:record.gmax ?? (record.battleLevel === 6)};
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
