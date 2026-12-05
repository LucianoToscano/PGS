'use strict';
// #500: validate a manually supplied, authorized catalog envelope. No fetching.
function inspect(envelope, now, allowedSources) {
  const bad = {state:'invalid',entries:[]};
  if (!envelope || envelope.version !== 1 || !Number.isSafeInteger(now) || !Array.isArray(allowedSources) ||
      !allowedSources.includes(envelope.source) || !Number.isSafeInteger(envelope.updated) ||
      !Number.isSafeInteger(envelope.expires) || envelope.updated > now || envelope.expires <= envelope.updated || !Array.isArray(envelope.entries)) return bad;
  if (envelope.expires <= now) return {state:'stale',entries:[]};
  const entries = new Map();
  for (const r of envelope.entries) {
    if (!r || !['id','opponent','type','species','form'].every(k => typeof r[k] === 'string' && r[k].trim())) return bad;
    const clean={id:r.id,opponent:r.opponent,type:r.type,species:r.species,form:r.form};
    if (entries.has(r.id) && JSON.stringify(entries.get(r.id)) !== JSON.stringify(clean)) return bad;
    entries.set(r.id,clean);
  }
  return {state:entries.size?'current':'empty',source:envelope.source,updated:envelope.updated,expires:envelope.expires,entries:[...entries.values()]};
}
module.exports = {inspect};
if (require.main === module) {
  const a=require('node:assert/strict');
  const r={id:'a',opponent:'fixture',type:'water',species:'s',form:'normal'};
  const e={version:1,source:'fixture',updated:1,expires:10,entries:[r,r]};
  a.equal(inspect(e,2,['fixture']).entries.length,1);
  a.equal(inspect(e,10,['fixture']).state,'stale');
  a.equal(inspect(e,2,[]).state,'invalid');
  a.equal(inspect({...e,entries:[r,{...r,form:'other'}]},2,['fixture']).state,'invalid');
  a.equal(inspect({...e,entries:[]},2,['fixture']).state,'empty');
}
