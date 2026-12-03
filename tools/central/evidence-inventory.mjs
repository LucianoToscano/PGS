// Central #560: local, read-only evidence inventory. No network or write access.
import { readFileSync } from 'node:fs';
import { pathToFileURL } from 'node:url';
import assert from 'node:assert/strict';
export function summarize(tasks){
 if(!Array.isArray(tasks))throw Error("Expected task array");
 const ids=new Set(), out={ready:0,review:0,missing:{evidence:0,auditTests:0,auditDecision:0,owner:0},idsNeedingReview:[]};
 for(const t of tasks){
  if(!t||!Number.isSafeInteger(t.id)||t.id<1||ids.has(t.id))throw Error("Invalid or duplicate task ID");
  ids.add(t.id);
  if(!["ready","review"].includes(t.status))continue;
  out[t.status]++;
  const absent=Object.keys(out.missing).filter(k=>typeof t[k]!=="string"||!t[k].trim());
  for(const k of absent)out.missing[k]++;
  if(absent.length)out.idsNeedingReview.push(t.id);
 }
 out.idsNeedingReview.sort((a,b)=>a-b);
 return out;
}
if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  if (process.argv[2] === '--self-test') {
    assert.deepEqual(summarize([{"id":2,"status":"review","evidence":"https://example.org","auditTests":"fixture","auditDecision":"candidate","owner":"test"},{"id":1,"status":"ready","evidence":" "},{"id":3,"status":"pending"}]),{"ready":1,"review":1,"missing":{"evidence":1,"auditTests":1,"auditDecision":1,"owner":1},"idsNeedingReview":[1]});
    assert.throws(()=>summarize([{id:1},{id:1}]));
    assert.throws(()=>summarize(null));
    console.log('synthetic evidence inventory passed');
  } else {
    if (process.argv.length !== 3) throw Error('Usage: node tools/central/evidence-inventory.mjs <local-backup.json>');
    const data=JSON.parse(readFileSync(process.argv[2],'utf8'));
    console.log(JSON.stringify(summarize(Array.isArray(data)?data:data.tasks??data.tarefas),null,2));
  }
}
