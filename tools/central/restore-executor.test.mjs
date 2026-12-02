import test from 'node:test';
import assert from 'node:assert/strict';
import { executeSafeRestore } from './restore-executor.mjs';
import { planRestore } from './restore-plan.mjs';

const old=[{id:1,title:'Historical',status:'ready'},{id:2,title:'Earlier',status:'pending'},{id:4,title:'Recover',status:'pending'}];
const base=[{id:1,title:'Current',status:'pending'},{id:2,title:'Approved',status:'done',manualStage:{stage:'done'}},{id:3,title:'New',status:'pending'}];
function environment(options={}){
 let current={revision:5,high_id:9,tasks:JSON.stringify(base)},snapshot=null;const events=[];
 const historical={revision:4,tasks:JSON.stringify(old)};
 const plan=planRestore(base,options.noop?base:old);
 const args={
  actor:{role:'browser'},row:current,historical,planHash:'preview',highId:9,
  makePlan:async()=>{events.push('plan');return {...plan,hash:'preview'}},
  verifyStage:async(n,p)=>{events.push('verify');assert.ok([1,4].includes(n.id));if(options.denied)throw Object.assign(Error('Denied'),{status:422})},
  writeBackup:async(row)=>{events.push('backup');if(options.writeFail)throw Error('Unavailable');snapshot={revision:row.revision,highId:row.high_id,tasks:JSON.parse(row.tasks)};return{gravado:!options.existing}},
  readBackup:async()=>{events.push('read');return options.missing?null:options.badRevision?{...snapshot,revision:4}:options.badHigh?{...snapshot,highId:8}:options.badData?{...snapshot,tasks:[]}:snapshot},
  persist:async(row,tasks)=>{events.push('persist');if(options.conflict||row.revision!==current.revision)throw Object.assign(Error('Conflict'),{status:409});current={revision:row.revision+1,high_id:Math.max(current.high_id,...tasks.map(t=>t.id)),tasks:JSON.stringify(tasks)};return current}
 };
 return {args,events,get current(){return current},get snapshot(){return snapshot}};
}
test('positive recovery persists ordinary changes and recovered records after exact backup',async()=>{const e=environment(),r=await executeSafeRestore(e.args),rows=JSON.parse(r.row.tasks);assert.equal(r.row.revision,6);assert.equal(r.row.high_id,9);assert.equal(rows.find(t=>t.id===1).title,'Historical');assert.deepEqual(rows.find(t=>t.id===2),base[1]);assert.deepEqual(rows.find(t=>t.id===3),base[2]);assert.equal(rows.find(t=>t.id===4).title,'Recover');assert.deepEqual(e.snapshot.tasks,base);assert.deepEqual(e.events,['plan','verify','verify','backup','read','persist'])});
test('accept existing backup only if exact',async()=>{const e=environment({existing:true});assert.equal((await executeSafeRestore(e.args)).row.revision,6)});
test('role denial precedes reads and writes',async()=>{const e=environment();e.args.actor={role:'agent'};await assert.rejects(executeSafeRestore(e.args),{status:403});assert.deepEqual(e.events,[]);assert.equal(e.current.revision,5)});
test('stale preview is rejected',async()=>{const e=environment();e.args.planHash='stale';await assert.rejects(executeSafeRestore(e.args),{status:409});assert.equal(e.current.revision,5);assert.ok(!e.events.includes('backup'))});
test('gate denial does not save',async()=>{const e=environment({denied:true});await assert.rejects(executeSafeRestore(e.args),{status:422});assert.equal(e.current.revision,5);assert.ok(!e.events.includes('backup'))});
for(const [label,opt,status] of [['write unavailable',{writeFail:true}],['missing backup',{missing:true},409],['wrong revision',{badRevision:true},409],['wrong highId',{badHigh:true},409],['wrong backup data',{badData:true},409],['CAS conflict',{conflict:true},409]]){
 test(label+' rejects before state mutation',async()=>{const e=environment(opt);await assert.rejects(executeSafeRestore(e.args),status?{status}:undefined);assert.equal(e.current.revision,5);if(opt.conflict)assert.deepEqual(e.snapshot.tasks,base);else assert.ok(!e.events.includes('persist'))});
}
test('no-op performs no backup or write',async()=>{const e=environment({noop:true});assert.equal((await executeSafeRestore(e.args)).row.revision,5);assert.deepEqual(e.events,['plan'])});

test('corrupt snapshot is rejected without state mutation',async()=>{const e=environment();e.args.readBackup=async()=>({revision:5,highId:9,tasks:null});await assert.rejects(executeSafeRestore(e.args),{status:409});assert.equal(e.current.revision,5);assert.ok(!e.events.includes('persist'))});
test('unreadable backup does not commit',async()=>{const e=environment();e.args.readBackup=async()=>{throw Error('Read failure')};await assert.rejects(executeSafeRestore(e.args),/Read failure/);assert.equal(e.current.revision,5);assert.ok(!e.events.includes('persist'))});
test('stale preview also rejects a no-op recovery',async()=>{const e=environment({noop:true});e.args.planHash='stale';await assert.rejects(executeSafeRestore(e.args),{status:409});assert.deepEqual(e.events,['plan'])});
test('missing eligible record rejects an inconsistent planner response',async()=>{const e=environment(),plan=await e.args.makePlan();e.args.makePlan=async()=>({...plan,tasks:plan.tasks.filter(t=>t.id!==4)});await assert.rejects(executeSafeRestore(e.args),{status:422});assert.equal(e.current.revision,5);assert.ok(!e.events.includes('backup'))});
test('unauthorized no-op does not disclose plan or backup',async()=>{const e=environment({noop:true});e.args.actor=null;await assert.rejects(executeSafeRestore(e.args),{status:403});assert.deepEqual(e.events,[])});
