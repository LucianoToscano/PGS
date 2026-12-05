'use strict';
// #484: offline grouping; no route execution, network or game writes.
function summarize(rows, now) {
  if (!Array.isArray(rows) || !Number.isSafeInteger(now)) throw new TypeError('invalid input');
  const seen = new Map(), conflicts = new Set();
  for (const r of rows) {
    if (!r || !['id','task','reward','source'].every(k => typeof r[k] === 'string' && r[k].trim()) ||
        !Number.isSafeInteger(r.amount) || r.amount <= 0 || !Number.isSafeInteger(r.expires) || r.expires <= now || typeof r.completed !== 'boolean') continue;
    const clean = {id:r.id, task:r.task, reward:r.reward, source:r.source, amount:r.amount, expires:r.expires, completed:r.completed};
    if (seen.has(r.id) && JSON.stringify(seen.get(r.id)) !== JSON.stringify(clean)) conflicts.add(r.id);
    else seen.set(r.id, clean);
  }
  const groups = new Map();
  for (const [id,r] of seen) {
    if (conflicts.has(id)) continue;
    const key = JSON.stringify([r.task,r.reward,r.source]);
    const g = groups.get(key) || {task:r.task,reward:r.reward,source:r.source,potential:0,confirmed:0};
    const field = r.completed ? 'confirmed' : 'potential';
    if (!Number.isSafeInteger(g[field]+r.amount)) throw new RangeError('reward overflow');
    g[field] += r.amount; groups.set(key,g);
  }
  return {groups:[...groups.values()], conflicts:conflicts.size};
}
module.exports = {summarize};
if (require.main === module) {
  const a = require('node:assert/strict');
  const r = {id:'a',task:'example',reward:'candy',source:'fixture',amount:25,expires:101,completed:false};
  const x = summarize([r,{...r},{...r,id:'b',completed:true},{...r,id:'c',expires:100}],100);
  a.deepEqual(x.groups,[{task:'example',reward:'candy',source:'fixture',potential:25,confirmed:25}]);
  a.equal(summarize([r,{...r,amount:50}],100).conflicts,1);
  a.deepEqual(summarize([{...r,completed:null}],100).groups,[]);
}
