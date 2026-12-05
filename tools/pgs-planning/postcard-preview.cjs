'use strict';
// #81: preview only, never deletes or changes the collection.
function preview(rows, selected, limit) {
  if (!Array.isArray(rows) || !Array.isArray(selected) || !Number.isSafeInteger(limit) || limit < 0) throw new TypeError('invalid input');
  const ids=new Set(), wanted=new Set(selected), eligible=[], kept=[];
  for (const r of rows) {
    if (!r || typeof r.id !== 'string' || !r.id || ids.has(r.id)) throw new TypeError('invalid or duplicate postcard');
    ids.add(r.id);
    if (wanted.has(r.id) && r.protected === false) eligible.push(r.id);
    else kept.push(r.id);
  }
  for (const id of wanted) if (!ids.has(id)) throw new TypeError('selection is stale');
  return {eligible,kept,remaining:kept.length,overLimit:Math.max(0,kept.length-limit),requiresConfirmation:true};
}
module.exports = {preview};
if (require.main === module) {
  const a=require('node:assert/strict');
  const rows=[{id:'a',protected:false},{id:'b',protected:true},{id:'c'}];
  a.deepEqual(preview(rows,['a','b','c'],1),{eligible:['a'],kept:['b','c'],remaining:2,overLimit:1,requiresConfirmation:true});
  a.throws(()=>preview(rows,['unknown'],1));
  a.throws(()=>preview([rows[0],rows[0]],['a'],1));
  a.equal(rows.length,3);
}
