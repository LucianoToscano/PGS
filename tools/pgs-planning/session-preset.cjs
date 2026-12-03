'use strict';
// #489: read-only import preview, no storage, account switch or credentials.
function preview(raw, scope, currentNames) {
  if (typeof raw !== 'string' || raw.length > 16384 || typeof scope !== 'string' || !scope || !Array.isArray(currentNames)) throw new TypeError('invalid preview');
  const e = JSON.parse(raw);
  const exact = (o,keys) => o && typeof o === 'object' && !Array.isArray(o) && Object.keys(o).length === keys.length && keys.every(k => Object.hasOwn(o,k));
  if (!exact(e,['version','scope','name','settings']) || e.version !== 1 || e.scope !== scope || typeof e.name !== 'string' || !e.name.trim() || e.name.length > 64) throw new TypeError('invalid envelope');
  const s=e.settings;
  if (!exact(s,['durationMinutes','notifyOnEnd']) || !Number.isSafeInteger(s.durationMinutes) || s.durationMinutes < 1 || s.durationMinutes > 1440 || typeof s.notifyOnEnd !== 'boolean') throw new TypeError('invalid preferences');
  const name=e.name.trim();
  return {name,conflict:currentNames.includes(name),settings:{durationMinutes:s.durationMinutes,notifyOnEnd:s.notifyOnEnd},requiresConfirmation:true};
}
module.exports = {preview};
if (require.main === module) {
  const a=require('node:assert/strict');
  const e={version:1,scope:'local-A',name:'Test',settings:{durationMinutes:10,notifyOnEnd:true}};
  a.equal(preview(JSON.stringify(e),'local-A',['Test']).conflict,true);
  a.throws(()=>preview(JSON.stringify(e),'local-B',[]));
  a.throws(()=>preview(JSON.stringify({...e,settings:{...e.settings,token:'fixture'}}),'local-A',[]));
  a.throws(()=>preview(JSON.stringify({...e,version:2}),'local-A',[]));
}
