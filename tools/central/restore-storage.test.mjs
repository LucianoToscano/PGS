import test from 'node:test';
import assert from 'node:assert/strict';
import { DatabaseSync } from 'node:sqlite';
import { mkdtemp, rm, writeFile, readFile, readdir } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { createHash } from 'node:crypto';
import { planRestore } from './restore-plan.mjs';
import { executeSafeRestore } from './restore-executor.mjs';
const current=[{id:1,title:'Current',status:'pending'},{id:2,title:'Accepted',status:'done',manualStage:{stage:'done'}},{id:3,title:'New',status:'pending'},{id:6,title:'Certified',status:'review',maturity:'HOMOLOGAÇÃO',gate512Receipt:'retained'}];
const historical=[{id:1,title:'Prior',status:'ready'},{id:2,title:'Old',status:'pending'},{id:4,title:'Recover',status:'pending',related:[1]},{id:6,title:'Old certification',status:'pending'},{id:7,title:'Missing reference',status:'pending',related:[99]}];
const digest=s=>createHash('sha256').update(s).digest('hex');
async function env(t,options={}) {
 const dir=await mkdtemp(join(tmpdir(),'central-restore-'));
 const file=join(dir,'fixture.sqlite'), db=new DatabaseSync(file);
 db.exec('CREATE TABLE central_state(id INTEGER PRIMARY KEY,revision INTEGER,tasks TEXT,updated_at TEXT); CREATE TABLE central_history(revision INTEGER PRIMARY KEY,tasks TEXT,updated_at TEXT); CREATE TABLE central_config(key TEXT PRIMARY KEY,value TEXT); CREATE TRIGGER audit_update AFTER UPDATE ON central_state BEGIN INSERT INTO central_history VALUES(NEW.revision,NEW.tasks,NEW.updated_at); END;');
 db.prepare('INSERT INTO central_state VALUES(1,5,?,?)').run(JSON.stringify(current),'2026-12-02T00:00:00Z');
 db.prepare('INSERT INTO central_history VALUES(4,?,?)').run(JSON.stringify(historical),'2026-12-01T00:00:00Z');
 db.prepare('INSERT INTO central_history VALUES(5,?,?)').run(JSON.stringify(current),'2026-12-02T00:00:00Z');
 db.prepare('INSERT INTO central_config VALUES(?,?)').run('high_id','9');
 t.after(async()=>{db.close();await rm(dir,{recursive:true,force:true})});
 const read=()=>({...db.prepare('SELECT revision,tasks,updated_at FROM central_state WHERE id=1').get(),high_id:Number(db.prepare('SELECT value FROM central_config WHERE key=?').get('high_id').value)});
 const row=read(), prior=db.prepare('SELECT revision,tasks FROM central_history WHERE revision=?').get(options.noop?5:4);
 const makePlan=async(r,h)=>{const plan=planRestore(JSON.parse(r.tasks),JSON.parse(h.tasks));return {...plan,hash:digest(JSON.stringify({current:r.revision,target:h.revision,rows:plan.rows,tasks:plan.tasks}))}};
 const backupFile=join(dir,'backup-5.json');
 const args={actor:{role:'browser'},row,historical:prior,planHash:(await makePlan(row,prior)).hash,makePlan,highId:row.high_id,verifyStage:async(next,before)=>{assert.ok([1,4].includes(next.id));assert.ok(!before||before.status!=='done');if(options.denied)throw Object.assign(Error('stage denied'),{status:422})},writeBackup:async(r)=>{const data={revision:r.revision,highId:r.high_id,tasks:JSON.parse(r.tasks)};try{await writeFile(backupFile,JSON.stringify(data),{flag:'wx'});return{gravado:true}}catch(e){if(e.code!=='EEXIST')throw e;return{gravado:false}}},readBackup:async()=>{try{return JSON.parse(await readFile(backupFile,'utf8'))}catch(e){if(e.code==='ENOENT')return null;throw e}},persist:async(old,tasks)=>{if(options.conflict){const other=new DatabaseSync(file);try{other.prepare('UPDATE central_state SET revision=revision+1 WHERE id=1').run()}finally{other.close()}}
  db.exec('BEGIN IMMEDIATE');try{const json=JSON.stringify(tasks);const result=db.prepare('UPDATE central_state SET revision=revision+1,tasks=?,updated_at=? WHERE id=1 AND revision=? RETURNING revision').get(json,'2026-12-02T01:00:00Z',old.revision);if(!result)throw Object.assign(Error('conflict'),{status:409});db.prepare("INSERT INTO central_config(key,value) VALUES('high_id',?) ON CONFLICT(key) DO UPDATE SET value=excluded.value").run(String(Math.max(old.high_id,...tasks.map(t=>t.id))));db.exec('COMMIT');return read()}catch(e){db.exec('ROLLBACK');throw e}}
 };
 return {args,read,db,dir,backupFile,file};
}
test('positive recovery persists to disk, preserves protected records, highId and history',async t=>{const e=await env(t);const r=await executeSafeRestore(e.args);assert.equal(r.row.revision,6);assert.equal(r.row.high_id,9);const db2=new DatabaseSync(e.file);try{const rows=JSON.parse(db2.prepare('SELECT tasks FROM central_state').get().tasks);assert.deepEqual(rows.find(x=>x.id===2),current[1]);assert.deepEqual(rows.find(x=>x.id===3),current[2]);assert.deepEqual(rows.find(x=>x.id===6),current[3]);assert.equal(rows.find(x=>x.id===1).title,'Prior');assert.equal(rows.find(x=>x.id===4).title,'Recover');assert.equal(rows.find(x=>x.id===7),undefined);assert.equal(db2.prepare('SELECT tasks FROM central_history WHERE revision=6').get().tasks,JSON.stringify(rows));assert.equal(db2.prepare('SELECT tasks FROM central_history WHERE revision=5').get().tasks,JSON.stringify(current))}finally{db2.close()}assert.deepEqual(JSON.parse(await readFile(e.backupFile,'utf8')).tasks,current)});
test('existing verified backup is reused without overwrite',async t=>{const e=await env(t);const exact=JSON.stringify({revision:5,highId:9,tasks:current});await writeFile(e.backupFile,exact);const result=await executeSafeRestore(e.args);assert.equal(result.row.revision,6);assert.equal(result.backup.gravado,false);assert.equal(await readFile(e.backupFile,'utf8'),exact)});
for(const [name,change] of [['revision',{revision:4}],['highId',{highId:8}],['tasks',{tasks:[]} ]])test('divergent backup '+name+' is refused before any database change',async t=>{const e=await env(t);const bad=JSON.stringify({revision:5,highId:9,tasks:current,...change});await writeFile(e.backupFile,bad);await assert.rejects(executeSafeRestore(e.args),{status:409});assert.equal(e.read().revision,5);assert.equal(await readFile(e.backupFile,'utf8'),bad);assert.equal(e.db.prepare('SELECT COUNT(*) AS n FROM central_history').get().n,2)});
test('real second SQLite connection creates a conflict and preserves both backup and concurrent state',async t=>{const e=await env(t,{conflict:true});await assert.rejects(executeSafeRestore(e.args),{status:409});assert.equal(e.read().revision,6);assert.equal(e.read().tasks,JSON.stringify(current));assert.equal(e.db.prepare('SELECT COUNT(*) AS n FROM central_history').get().n,3);assert.deepEqual(JSON.parse(await readFile(e.backupFile,'utf8')).tasks,current)});
test('no-op leaves database and backup directory untouched',async t=>{const e=await env(t,{noop:true});const r=await executeSafeRestore(e.args);assert.equal(r.row.revision,5);assert.ok(!(await readdir(e.dir)).some(x=>x.endsWith('.json')))});
test('stage denial happens before disk backup or commit',async t=>{const e=await env(t,{denied:true});await assert.rejects(executeSafeRestore(e.args),{status:422});assert.equal(e.read().revision,5);assert.ok(!(await readdir(e.dir)).some(x=>x.endsWith('.json')))});
