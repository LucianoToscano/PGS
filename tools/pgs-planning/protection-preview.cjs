'use strict';
// Consultative offline preview only. No inventory reads, writes, transfer or authorization.
// absent means no configured protection is proven, not permission to act.
function preview(record, threshold) {
  if (!Number.isInteger(threshold) || threshold < 0 || threshold > 100) throw new RangeError('threshold must be integer 0..100');
  if (!record || typeof record !== 'object' || Array.isArray(record)) throw new TypeError('record must be an object');
  const reasons = [], uncertain = [];
  for (const field of ['favorite','event','costume','inGym']) {
    const value = record[field];
    if (value === true) reasons.push(field);
    else if (value !== false) uncertain.push(field);
  }
  let lower = 0, missing = 0;
  for (const field of ['attack','defense','stamina']) {
    const v = record[field];
    if (Number.isInteger(v) && v >= 0 && v <= 15) lower += v;
    else missing++;
  }
  const upper = lower + missing * 15;
  if (lower * 100 >= threshold * 45) reasons.push('iv-minimum');
  else if (upper * 100 >= threshold * 45) uncertain.push('iv-threshold');
  return {state: reasons.length ? 'protected' : uncertain.length ? 'unknown' : 'absent', reasons, uncertain, iv: {lower,upper,complete:missing===0}};
}

function batchPreview(records, threshold) {
  if (!Array.isArray(records) || records.length > 2000) throw new RangeError('expected at most 2000 records');
  if (!Number.isInteger(threshold) || threshold < 0 || threshold > 100) throw new RangeError('threshold must be integer 0..100');
  const rows = records.map((record,index)=>({index,...preview(record,threshold)}));
  const counts = {protected:0,unknown:0,absent:0};
  for (const row of rows) counts[row.state]++;
  return {rows,counts};
}

function selfTest() {
  let assertions=0;
  const check=(value)=>{if(!value) throw new Error('fixture failed at '+assertions); assertions++;};
  const base={favorite:false,event:false,costume:false,inGym:false};
  const full={...base,attack:15,defense:15,stamina:15};
  check(preview(full,100).state==='protected');
  check(preview({...base,attack:0,defense:0,stamina:0},1).state==='absent');
  check(preview({...full,favorite:true},100).reasons.join(',')==='favorite,iv-minimum');
  check(preview({...base,favorite:null,attack:0,defense:0,stamina:0},100).state==='unknown');
  check(preview({...base,event:true,attack:0,defense:0,stamina:0},100).state==='protected');
  check(preview({...base,attack:15,defense:15},66).iv.complete===false);
  check(preview({...base,attack:15,defense:15},66).state==='protected');
  check(preview({...base,attack:15,defense:15},67).state==='unknown');
  check(preview({...base,attack:0,defense:0},34).state==='absent');
  check(preview({...base,attack:16,defense:0,stamina:0},20).state==='unknown');
  check(preview({...base,attack:'15',defense:0,stamina:0},20).state==='unknown');
  check(preview({...base,attack:true,defense:0,stamina:0},20).state==='unknown');
  const input=Object.freeze([Object.freeze(full),Object.freeze({...base,attack:0,defense:0,stamina:0}),Object.freeze({})]);
  const out=batchPreview(input,100);
  check(JSON.stringify(out.counts)==='{"protected":1,"unknown":1,"absent":1}');
  check(out.rows.map(r=>r.index).join(',')==='0,1,2');
  check(!('favorite' in out.rows[0]));
  for(const f of [()=>batchPreview([],NaN),()=>batchPreview(Array(2001).fill(full),100),()=>preview(null,100),()=>preview(full,-1)]) {
    let rejected=false;try{f()}catch(e){rejected=true}check(rejected);
  }
  for(const absent of ['attack','defense','stamina']) for(let a=0;a<=15;a++) for(let b=0;b<=15;b++) for(let t=0;t<=100;t++){
    const keys=['attack','defense','stamina'].filter(k=>k!==absent);
    const result=preview({...base,[keys[0]]:a,[keys[1]]:b},t);
    const possible=Array.from({length:16},(_,n)=>(a+b+n)*100>=t*45);
    check(result.state===(possible.every(Boolean)?'protected':possible.some(Boolean)?'unknown':'absent'));
  }
  return assertions;
}

module.exports = {preview,batchPreview};
if (require.main === module) console.log('Assertions passed: '+selfTest());
