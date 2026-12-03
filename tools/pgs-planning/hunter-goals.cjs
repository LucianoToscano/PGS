'use strict';
// #486: count manually supplied observations; never interact with the game.
function progress(goal, observations, scope, now) {
  if (!goal || typeof scope !== 'string' || !scope || !Number.isSafeInteger(now) || !Array.isArray(observations) ||
      typeof goal.species !== 'string' || !goal.species || typeof goal.form !== 'string' || !goal.form ||
      !Number.isSafeInteger(goal.target) || goal.target < 1 || typeof goal.shinyOnly !== 'boolean') throw new TypeError('invalid goal');
  const seen = new Map(), conflicts = new Set();
  for (const r of observations) {
    if (!r || r.scope !== scope || typeof r.id !== 'string' || !r.id || typeof r.source !== 'string' || !r.source ||
        !Number.isSafeInteger(r.expires) || r.expires <= now || typeof r.species !== 'string' || typeof r.form !== 'string' ||
        !['found','confirmed'].includes(r.state) || ![true,false,null].includes(r.shiny)) continue;
    const data = [r.species,r.form,r.shiny,r.source];
    const old = seen.get(r.id);
    if (old && JSON.stringify(old.data) !== JSON.stringify(data)) conflicts.add(r.id);
    else if (!old || r.state === 'confirmed') seen.set(r.id,{data,state:r.state});
  }
  let found=0, confirmed=0;
  for (const [id,r] of seen) {
    if (conflicts.has(id) || r.data[0] !== goal.species || r.data[1] !== goal.form || (goal.shinyOnly && r.data[2] !== true)) continue;
    found++; if (r.state === 'confirmed') confirmed++;
  }
  return {found,confirmed,remaining:Math.max(0,goal.target-confirmed),conflicts:conflicts.size};
}
module.exports = {progress};
if (require.main === module) {
  const a = require('node:assert/strict');
  const g={species:'s',form:'normal',target:2,shinyOnly:true};
  const r={id:'1',scope:'A',source:'fixture',expires:11,species:'s',form:'normal',shiny:true,state:'found'};
  a.deepEqual(progress(g,[r,{...r,state:'confirmed'},{...r,id:'2',scope:'B'},{...r,id:'3',shiny:null}], 'A',10),{found:1,confirmed:1,remaining:1,conflicts:0});
  a.equal(progress(g,[r,{...r,shiny:false}], 'A',10).conflicts,1);
  a.equal(progress(g,[r], 'A',11).found,0);
}
