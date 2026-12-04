import test from 'node:test';
import assert from 'node:assert/strict';
import { createGate } from './gate-r715.mjs';

const gate=createGate();
const fixture=()=>({id:991,title:'Synthetic test only',description:'Synthetic requirement',category:'Engenharia e QA',origin:'PGS / manual',kind:'Correção',status:'ready',priority:'P1',maturity:'Pronta',source:'https://github.com/LucianoToscano/PGS'});
const mark=(stage,status,action='swipe')=>({stage,status,action,at:new Date().toISOString()});
const agent={role:'agent'},browser={role:'browser'};
const record='https://github.com/LucianoToscano/PGS/blob/'+'a'.repeat(40)+'/fixture.md';
const delivery=()=>({scope:'web',requirement:'Synthetic fixture',version:'fixture-v1',criteria:'Test only',verifiedAt:new Date().toISOString(),evidence:record,test:{result:'pass',evidence:record},deployment:{id:'synthetic',url:'https://pgs-central.lucianotoscano.workers.dev/',active:true,evidence:record}});
function env(){const grants=new Map(),history=new Map();const db={prepare(sql){return{bind(key){return{first:async()=>sql.includes('central_history')?(history.has(key)?{tasks:history.get(key)}:null):(grants.has(key)?{value:grants.get(key)}:null)}}}}};return{db,grants,history}}
const row=(revision,...tasks)=>({revision,tasks:JSON.stringify(tasks)});
const promote=t=>({...t,status:'review',maturity:'HOMOLOGAÇÃO — fixture'});
const done=t=>({...t,status:'done',maturity:'Homologação confirmada',manualStage:mark('done','done')});
async function grant(e,t,revision=10,d=delivery()){const g={schema:1,taskId:t.id,revision,from:gate.stage(t),target:'homolog',taskHash:await gate.sha(t),delivery:d,reviewedBy:'Fixture technical reviewer',reviewedAt:new Date().toISOString(),reviewRecord:record};e.grants.set('gate512:grant:'+t.id+':homolog',JSON.stringify(g));return g}
test('missing grant denies protected promotion',async()=>{const e=env(),t=fixture();await assert.rejects(gate.apply(e.db,row(10,t),promote(t),t,agent),{status:422})});
test('server-owned receipt cannot be injected',async()=>{const e=env(),t=fixture();await assert.rejects(gate.apply(e.db,row(10,t),{...promote(t),gate512Receipt:'fake'},t,agent),{status:422})});
test('unchanged task survives unrelated revision advance',async()=>{const e=env(),t=fixture();await grant(e,t,10);const h=promote(t);await gate.apply(e.db,row(11,t),h,t,agent);assert.equal(h.gate512Scope,'web');assert.equal(h.gate512Version,'fixture-v1');assert.ok(h.gate512Receipt)});
test('future grant is denied',async()=>{const e=env(),t=fixture();await grant(e,t,12);await assert.rejects(gate.apply(e.db,row(11,t),promote(t),t,agent),{status:422})});
test('changed task hash invalidates grant',async()=>{const e=env(),t=fixture();await grant(e,t);const changed={...t,notes:'Changed after review'};await assert.rejects(gate.apply(e.db,row(10,changed),promote(changed),changed,agent),{status:422})});
test('scope cannot change while promoting',async()=>{const e=env(),t=fixture();await grant(e,t);await assert.rejects(gate.apply(e.db,row(10,t),{...promote(t),title:'different'},t,agent),{status:422})});
test('legacy recertification requires actual grant; no status change or acceptance',async()=>{const e=env(),h=promote(fixture());await assert.rejects(gate.recertify(e.db,row(10,h),h),{status:422});await grant(e,h);const next=await gate.recertify(e.db,row(11,h),h);assert.equal(next.status,h.status);assert.equal(next.maturity,h.maturity);assert.ok(next.gate512Proof);assert.equal(next.gate512Acceptance,undefined);assert.deepEqual(await gate.recertify(e.db,row(12,next),next),next)});
test('agent cannot conclude; only owner gesture',async()=>{const e=env(),h=promote(fixture());await grant(e,h);const certified=await gate.recertify(e.db,row(10,h),h);await assert.rejects(gate.apply(e.db,row(11,certified),done(certified),certified,agent,true),{status:403});await assert.rejects(gate.apply(e.db,row(11,certified),{...done(certified),manualStage:undefined},certified,browser,true),{status:403});const d=done(certified);await gate.apply(e.db,row(11,certified),d,certified,browser,true);assert.equal(d.gate512Acceptance.version,'fixture-v1');assert.equal(d.gate512Acceptance.physicalAttestation,'not-applicable')});
test('ready cannot skip to done',async()=>{const e=env(),t=fixture();await grant(e,t);await assert.rejects(gate.apply(e.db,row(10,t),done(t),t,browser,true),{status:403})});
test('acceptance cannot be overwritten or silently reopened by agent',async()=>{const e=env(),h=promote(fixture());await grant(e,h);const t=await gate.recertify(e.db,row(10,h),h),d=done(t);await gate.apply(e.db,row(11,t),d,t,browser,true);await assert.rejects(gate.apply(e.db,row(12,d),{...d,maturity:'changed'},d,agent),{status:403});await assert.rejects(gate.apply(e.db,row(12,d),{...d,status:'progress'},d,agent),{status:403})});
test('scope edit of certified task requires reopen',async()=>{const e=env(),h=promote(fixture());await grant(e,h);const t=await gate.recertify(e.db,row(10,h),h);await assert.rejects(gate.apply(e.db,row(11,t),{...t,description:'different'},t,agent),{status:422})});
test('undo restores previous snapshot and original receipt',async()=>{const e=env(),h=promote(fixture());await grant(e,h);const t=await gate.recertify(e.db,row(10,h),h),d=done(t);await gate.apply(e.db,row(11,t),d,t,browser,true);e.history.set(11,JSON.stringify([t]));const prior={...t,manualStage:mark('homolog','review','undo'),updated:new Date().toISOString()};assert.equal((await gate.apply(e.db,row(12,d),prior,d,browser,true)).undo,true);assert.equal(prior.gate512Receipt,t.gate512Receipt);assert.equal(prior.gate512Acceptance,undefined)});
test('forged undo fails',async()=>{const e=env(),h=promote(fixture());await grant(e,h);const t=await gate.recertify(e.db,row(10,h),h),d=done(t);await gate.apply(e.db,row(11,t),d,t,browser,true);e.history.set(11,JSON.stringify([t]));await assert.rejects(gate.apply(e.db,row(12,d),{...t,title:'different',manualStage:mark('homolog','review','undo')},d,browser,true),{status:422})});
test('Android needs signed artifact and exact CI',()=>{assert.equal(gate.verifyDelivery({...delivery(),scope:'android'}),false);assert.equal(gate.verifyDelivery(delivery()),true)});
test('versioned Appwrite evidence and historical Worker evidence are accepted',()=>{
 const path='/api/arquivos?caminho=auditorias%2Ffixture.json&versao=36b3014d-ac46-4ff8-b91c-73923699c36b';
 const current='https://pgs-central.appwrite.network'+path;
 const historical='https://pgs-central.lucianotoscano.workers.dev'+path;
 for(const evidence of [current,historical]){
  const d=delivery();
  d.evidence=evidence;
  d.test.evidence=evidence;
  d.deployment.evidence=evidence;
  assert.equal(gate.verifyDelivery(d),true);
 }
 assert.equal(gate.verifyDelivery({...delivery(),evidence:current.split('&')[0]}),false);
 assert.equal(gate.verifyDelivery({...delivery(),evidence:'https://pgs-central.appwrite.network.example.com'+path}),false);
});
