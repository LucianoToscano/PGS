import {test} from "node:test";
import assert from "node:assert/strict";
import {DatabaseSync} from "node:sqlite";
import {readFileSync} from "node:fs";
import worker,{cleanup} from "./worker.mjs";
function fixture(){
 const raw=new DatabaseSync(":memory:");raw.exec("PRAGMA foreign_keys=ON");raw.exec(readFileSync(new URL("./migrations/0001.sql",import.meta.url),"utf8"));
 raw.exec(readFileSync(new URL("./migrations/0003.sql",import.meta.url),"utf8"));
 raw.exec(readFileSync(new URL("./migrations/0004.sql",import.meta.url),"utf8"));
 const DB={prepare(sql){return {bind(...args){return {async first(){return raw.prepare(sql).get(...args)||null},async all(){return {results:raw.prepare(sql).all(...args)}},async run(){return {meta:{changes:Number(raw.prepare(sql).run(...args).changes)}}}}}}},async batch(stmts){raw.exec("BEGIN");try{const results=[];for(const s of stmts)results.push(await s.run());raw.exec("COMMIT");return results;}catch(e){raw.exec("ROLLBACK");throw e;}}};
 const ok={limit:async()=>({success:true})};
 const env={DB,LIVE_ENABLED:"true",ENROLLMENT_SECRET:"e".repeat(40),ADMIN_SECRET:"a".repeat(40),REGISTER_LIMIT:ok,EVENT_LIMIT:ok};
 const now=Math.floor(Date.now()/1000);
 const call=async(path,method="GET",body,secret,extra={})=>worker.fetch(new Request("https://pgs.test"+path,{method,headers:{"content-type":"application/json",...(secret?{authorization:"Bearer "+secret}:{}),...extra},...(body===undefined?{}:{body:JSON.stringify(body)})}),env);
 const reg=(position=true,catches=true)=>call("/v1/register","POST",{app_version:"0.3.10",build:"nonroot",consent:{version:1,position,catches}},null,{"x-pgs-enrollment":env.ENROLLMENT_SECRET});
 const regV2=(position=true,catches=true,encounters=true)=>call("/v1/register","POST",{app_version:"0.3.10",build:"nonroot",consent:{version:2,position,catches,encounters}},null,{"x-pgs-enrollment":env.ENROLLMENT_SECRET});
 const pos={eid:"0000000000000001",type:"pos",ts:now,lat:10,lon:20,activity:"idle"};
 const cat={eid:"0000000000000002",type:"catch",ts:now,lat:10,lon:20,dex:25,form:0,costume:0,shiny:false,iv:[15,15,15],cp:500,level:20,kind:"wild"};
 const enc={eid:"0000000000000005",type:"encounter",ts:now,lat:10,lon:20,dex:25,form:0,costume:0,shiny:true,iv:[15,15,15],cp:500,level:20,kind:"wild",source:"shiny-scan",encounter_id:"12345"};
 const send=(secret,events)=>call("/v1/events","POST",{v:1,events},secret);
 return {raw,DB,env,now,call,reg,regV2,pos,cat,enc,send};
}
test("closed default, enrollment and explicit granular consent",async()=>{
 const f=fixture();f.env.LIVE_ENABLED="false";assert.equal((await f.reg()).status,503);
 f.env.LIVE_ENABLED="true";assert.equal((await f.call("/v1/register","POST",{})).status,403);
 assert.equal((await f.call("/v1/register","POST",{app_version:"0.3.10"},null,{"x-pgs-enrollment":f.env.ENROLLMENT_SECRET})).status,400);
 assert.equal((await f.reg(false,false)).status,400);
 f.env.REGISTER_LIMIT={limit:async()=>({success:false})};assert.equal((await f.reg()).status,429);
 assert.equal(f.raw.prepare("SELECT count(*) n FROM installs").get().n,0);
});
test("protocol, separate permissions, allowlist and idempotency",async()=>{
 const f=fixture();const reg=await f.reg(false,true);assert.equal(reg.status,201);const u=await reg.json();assert.equal(u.secret.length,64);
 assert.notEqual(f.raw.prepare("SELECT secret_hash FROM installs").get().secret_hash,u.secret);
 assert.equal((await f.send("0".repeat(64),[f.cat])).status,401);
 const res=await f.send(u.secret,[f.pos,f.cat,{...f.cat,eid:"0000000000000003",trainer:"private"}]);assert.equal(res.status,202);
 assert.deepEqual(await res.json(),{accept:true,interval_s:15,accepted:1,rejected:2});
 await f.send(u.secret,[f.cat]);assert.equal(f.raw.prepare("SELECT count(*) n FROM catches").get().n,1);
 const data=await (await f.call("/v1/me","GET",undefined,u.secret)).json();assert.equal(data.position,null);assert.equal(data.catches.length,1);
 const other=await (await f.reg()).json();assert.equal((await (await f.call("/v1/me","GET",undefined,other.secret)).json()).catches.length,0);
});
test("private map, marker expiry, bye and stale replay",async()=>{
 const f=fixture();const u=await (await f.reg()).json();await f.send(u.secret,[f.pos,f.cat]);
 assert.equal((await f.call("/v1/admin/map")).status,401);
 const map=await (await f.call("/v1/admin/map","GET",undefined,f.env.ADMIN_SECRET)).json();assert.equal(map.positions.length,1);assert.equal(map.catches.length,1);
 await f.send(u.secret,[{type:"bye",ts:f.now,eid:"0000000000000004"}]);await f.send(u.secret,[f.pos]);
 assert.equal((await (await f.call("/v1/me","GET",undefined,u.secret)).json()).position,null);
 await f.send(u.secret,[{...f.pos,ts:f.now-121}]);assert.equal(f.raw.prepare("SELECT lat FROM installs").get().lat,null);
 await cleanup(f.DB,f.now+7*86400+1);assert.equal(f.raw.prepare("SELECT count(*) n FROM catches").get().n,0);
});
test("nickname, rate limit, revocation and cascade deletion",async()=>{
 const f=fixture();const u=await (await f.reg()).json();await f.send(u.secret,[f.pos,f.cat]);
 assert.equal((await f.call("/v1/me","PATCH",{name:"Teste"},u.secret)).status,200);
 assert.equal((await f.call("/v1/me","PATCH",{name:"name@example.com"},u.secret)).status,400);
 f.env.LIVE_ENABLED="false";assert.equal((await f.send(u.secret,[f.pos])).status,503);
 f.env.EVENT_LIMIT={limit:async()=>({success:false})};
 assert.equal((await f.call("/v1/me","DELETE",undefined,u.secret)).status,200);
 assert.equal(f.raw.prepare("SELECT count(*) n FROM catches").get().n,0);
 assert.equal(f.raw.prepare("SELECT count(*) n FROM installs").get().n,0);
 assert.equal((await f.send(u.secret,[f.cat])).status,401);
});
test("bounded payload and unknown routes",async()=>{
 const f=fixture();const u=await (await f.reg()).json();assert.equal((await f.send(u.secret,Array(101).fill(f.cat))).status,400);
 assert.equal((await f.call("/v1/events","POST",{v:1,events:["x".repeat(70000)]},u.secret)).status,413);
 assert.equal((await f.call("/v1/public/map")).status,404);
});

test("catch history works without coordinates and respects position consent", async () => {
  const f = fixture();
  const {lat, lon, ...capture} = f.cat;
  for (const position of [false, true]) {
    const user = await (await f.reg(position, true)).json();
    const batch = [capture, {...f.cat, eid: "1000000000000002"}, {...capture, lat}];
    const result = await (await f.send(user.secret, batch)).json();
    assert.equal(result.accepted, 2);
    assert.equal(result.rejected, 1);
    const history = await (await f.call("/v1/me", "GET", undefined, user.secret)).json();
    for (const item of history.catches) {
      const located = position && item.eid === batch[1].eid;
      assert.equal(item.lat, located ? lat : undefined);
      assert.equal(item.lon, located ? lon : undefined);
    }
  }
});

test("migration removes old capture coordinates for catches-only installations", async () => {
  const f = fixture();
  for (const position of [false, true]) {
    const user = await (await f.reg(position, true)).json();
    f.raw.prepare("INSERT INTO catches VALUES(?,?,?,?)").run(user.id, f.cat.eid, f.now, JSON.stringify(f.cat));
  }
  f.raw.exec(readFileSync(new URL("./migrations/0002.sql", import.meta.url), "utf8"));
  const rows = f.raw.prepare("SELECT share_position,data FROM catches JOIN installs ON install_id=id").all();
  assert.equal(rows.length, 2);
  for (const row of rows) {
    const {lat, lon, ...rest} = JSON.parse(row.data);
    assert.equal(lat, row.share_position ? f.cat.lat : undefined);
    assert.equal(lon, row.share_position ? f.cat.lon : undefined);
    assert.equal(rest.eid, f.cat.eid);
  }
});

test("administrator issues a ten-minute single-use mobile invitation", async () => {
  const f = fixture();
  const issue = token => f.call("/v1/admin/invites","POST",undefined,token);
  const pair = (code, position = true) => f.call("/v1/register","POST",
    {consent:{version:1,position,catches:false}},null,{"x-pgs-invite":code});
  assert.equal((await issue()).status,401);
  const invitation = await (await issue(f.env.ADMIN_SECRET)).json();
  assert.match(invitation.code,/^[a-f0-9]{64}$/);
  assert.notEqual(f.raw.prepare("SELECT code_hash FROM enrollment_invites").get().code_hash,invitation.code);
  assert.equal((await pair(invitation.code,false)).status,400);
  const first = await pair(invitation.code);
  assert.equal(first.status,201);
  const user = await first.json();
  assert.equal((await pair(invitation.code)).status,403);
  assert.equal((await f.send(user.secret,[f.pos])).status,202);
  assert.equal((await f.call("/v1/me","DELETE",undefined,user.secret)).status,200);
  const second = await (await issue(f.env.ADMIN_SECRET)).json();
  f.raw.exec("UPDATE enrollment_invites SET expires_at=0");
  assert.equal((await pair(second.code)).status,403);
  assert.equal(f.raw.prepare("SELECT count(*) n FROM installs").get().n,0);
});

test("position revocation is permanent for the installation and purges coordinates", async () => {
  const f=fixture();const u=await (await f.reg()).json();
  await f.send(u.secret,[f.pos,f.cat]);
  assert.equal((await f.call("/v1/me/position","DELETE")).status,401);
  assert.equal((await f.call("/v1/me/position","POST",{},u.secret)).status,405);
  f.env.LIVE_ENABLED="false";
  f.env.EVENT_LIMIT={limit:async()=>({success:false})};
  assert.equal((await f.call("/v1/me/position","DELETE",undefined,u.secret)).status,200);
  assert.equal((await f.call("/v1/me/position","DELETE",undefined,u.secret)).status,200);
  f.env.LIVE_ENABLED="true";f.env.EVENT_LIMIT={limit:async()=>({success:true})};
  const history=await (await f.call("/v1/me","GET",undefined,u.secret)).json();
  assert.equal(history.position,null);assert.equal(history.consent.position,false);
  assert.equal(history.consent.catches,true);assert.equal(history.catches.length,1);
  assert.equal(history.catches[0].lat,undefined);assert.equal(history.catches[0].lon,undefined);
  const receipt=await (await f.send(u.secret,[f.pos,{...f.cat,eid:"1000000000000002"}])).json();
  assert.equal(receipt.accepted,1);
  const rows=f.raw.prepare("SELECT data FROM catches").all();
  assert.equal(rows.length,2);for(const row of rows){assert.equal(JSON.parse(row.data).lat,undefined);assert.equal(JSON.parse(row.data).lon,undefined);}
});

test("catch revocation deletes history without deleting position or another installation",async()=>{
  const f=fixture();const u=await (await f.reg()).json();const other=await (await f.reg()).json();
  await f.send(u.secret,[f.pos,f.cat]);await f.send(other.secret,[f.cat]);
  assert.equal((await f.call("/v1/me/catches","DELETE",undefined,u.secret)).status,200);
  const history=await (await f.call("/v1/me","GET",undefined,u.secret)).json();
  assert.equal(history.consent.catches,false);assert.equal(history.consent.position,true);
  assert.equal(history.catches.length,0);assert.equal(history.position.lat,f.pos.lat);
  assert.equal((await (await f.send(u.secret,[{...f.cat,eid:"1000000000000002"}])).json()).accepted,0);
  assert.equal(f.raw.prepare("SELECT count(*) n FROM catches WHERE install_id=?").get(other.id).n,1);
});

test("stale authorization snapshot cannot persist coordinates after revocation",async()=>{
  const f=fixture();const u=await (await f.reg()).json();
  const batch=f.DB.batch.bind(f.DB);
  f.DB.batch=async(stmts)=>{
    f.raw.prepare("UPDATE installs SET share_position=0 WHERE id=?").run(u.id);
    return batch(stmts);
  };
  await f.send(u.secret,[f.cat]);
  const data=JSON.parse(f.raw.prepare("SELECT data FROM catches").get().data);
  assert.equal(data.lat,undefined);assert.equal(data.lon,undefined);
});

test("admin map requires explicit bearer authentication",async()=>{
  const f=fixture();
  assert.equal((await f.call("/v1/admin/map","GET",undefined,null,{authorization:f.env.ADMIN_SECRET})).status,401);
  assert.equal((await f.call("/v1/admin/map","GET",undefined,f.env.ADMIN_SECRET)).status,200);
});

test("self enrollment is operator controlled and explicit", async()=>{
  const f=fixture(), body={consent:{version:1,position:true,catches:true}};
  const self=(b=body,headers={})=>f.call("/v1/register","POST",b,null,headers);
  assert.equal((await self()).status,403);
  f.env.SELF_ENROLLMENT_ENABLED="true";
  assert.equal((await self()).status,503);
  f.env.SELF_ENROLLMENT_MAX="2";
  assert.equal((await self({consent:{version:1,position:false,catches:false}})).status,400);
  assert.equal((await self(body,{"x-pgs-enrollment":"invalid"})).status,403);
  assert.equal((await self(body,{"x-pgs-invite":""})).status,403);
  assert.equal((await self(body,{"x-pgs-enrollment":""})).status,403);
  f.env.LIVE_ENABLED="false";
  assert.equal((await self()).status,503);
  assert.equal(f.raw.prepare("SELECT count(*) n FROM installs").get().n,0);
});
test("bounded automatic enrollment maintains private scopes and capacity", async()=>{
  const f=fixture();
  f.env.SELF_ENROLLMENT_ENABLED="true";f.env.SELF_ENROLLMENT_MAX="1";
  const self=()=>f.call("/v1/register","POST",{consent:{version:1,position:true,catches:true}});
  const a=await self();assert.equal(a.status,201);const u=await a.json();
  assert.equal((await self()).status,503);
  assert.equal(f.raw.prepare("SELECT count(*) n FROM installs").get().n,1);
  assert.equal((await f.send(u.secret,[f.pos,f.cat])).status,202);
  assert.equal((await f.call("/v1/admin/map")).status,401);
  assert.equal((await f.call("/v1/me","DELETE",undefined,u.secret)).status,200);
  assert.equal((await self()).status,201);
});
test("automatic enrollment also uses a shared rate-limit key",async()=>{
  const f=fixture();f.env.SELF_ENROLLMENT_ENABLED="true";f.env.SELF_ENROLLMENT_MAX="2";
  const seen=[];f.env.REGISTER_LIMIT={limit:async({key})=>{seen.push(key);return {success:key!=="self-enroll-global"}}};
  const r=await f.call("/v1/register","POST",{consent:{version:1,position:true,catches:true}},null,{"cf-connecting-ip":"192.0.2.1"});
  assert.equal(r.status,429);assert.deepEqual(seen,["192.0.2.1","self-enroll-global"]);
  assert.equal(f.raw.prepare("SELECT count(*) n FROM installs").get().n,0);
});

test("private admin visual panel serves static isolated shell without exposing data or secrets", async () => {
  const f = fixture();
  const u = await (await f.reg()).json();
  await f.call("/v1/me", "PATCH", {name: "Operador1"}, u.secret);
  await f.send(u.secret, [f.pos, f.cat]);

  const post = await f.call("/admin", "POST", {});
  assert.equal(post.status, 405);

  const panel = await f.call("/admin", "GET");
  assert.equal(panel.status, 200);
  assert.match(panel.headers.get("content-type") || "", /^text\/html\b/i);
  assert.equal(panel.headers.get("cache-control"), "no-store");
  assert.equal(panel.headers.get("referrer-policy"), "no-referrer");
  const csp = panel.headers.get("content-security-policy") || "";
  assert.match(csp, /default-src 'none'/);
  assert.match(csp, /connect-src 'self'/);
  assert.match(csp, /frame-ancestors 'none'/);
  assert.equal(panel.headers.get("x-frame-options"),"DENY");
  const html = await panel.text();
  assert.ok(html.includes("PGS LiveShare"));
  assert.ok(!html.includes("Operador1"));
  assert.ok(!html.includes(f.env.ADMIN_SECRET));
  assert.ok(!html.includes(u.secret));

  const map = await (await f.call("/v1/admin/map", "GET", undefined, f.env.ADMIN_SECRET)).json();
  assert.equal(map.catches[0].alias, "Operador1");
  assert.deepEqual(map.stats, {
    installs_total: 1,
    active_positions: 1,
    recent_catches: 1,
    recent_encounters: 0,
    live_enabled: true
  });
});


test("encounter requires explicit consent v2 and the encounters scope", async () => {
  const f = fixture();
  const v1 = await (await f.reg()).json();
  assert.equal((await (await f.send(v1.secret, [f.enc])).json()).accepted, 0);
  const v2off = await (await f.regV2(true, true, false)).json();
  assert.equal((await (await f.send(v2off.secret, [f.enc])).json()).accepted, 0);
  const v2 = await (await f.regV2()).json();
  assert.equal((await (await f.send(v2.secret, [f.enc])).json()).accepted, 1);
  assert.equal(f.raw.prepare("SELECT count(*) n FROM encounters").get().n, 1);
  const me = await (await f.call("/v1/me", "GET", undefined, v2.secret)).json();
  assert.equal(me.consent.version, 2);
  assert.equal(me.consent.encounters, true);
  assert.equal(me.encounters.length, 1);
  assert.equal(me.encounters[0].source, "shiny-scan");
  assert.equal(me.encounters[0].encounter_id, "12345");
  // A v1 install keeps version 1 and no encounters scope.
  const me1 = await (await f.call("/v1/me", "GET", undefined, v1.secret)).json();
  assert.equal(me1.consent.version, 1);
  assert.equal(me1.consent.encounters, false);
  assert.equal(me1.encounters.length, 0);
});

test("encounter validation rejects wrong kind, source and fields, allows unknown IV", async () => {
  const f = fixture();
  const u = await (await f.regV2()).json();
  const bad = [
    {...f.enc, kind: "raid"},
    {...f.enc, source: "manual"},
    {...f.enc, dex: 0},
    {...f.enc, iv: [16, 0, 0]},
    {...f.enc, encounter_id: "abc"},
    {...f.enc, ts: f.now - 8 * 86400},
    {...f.enc, eid: "xyz"},
    {...f.enc, trainer: "private"},
  ];
  for (const e of bad) assert.equal((await (await f.send(u.secret, [e])).json()).accepted, 0);
  const unknown = {...f.enc, eid: "0000000000000006", iv: null, cp: null, level: null};
  assert.equal((await (await f.send(u.secret, [unknown])).json()).accepted, 1);
  const stored = JSON.parse(f.raw.prepare("SELECT data FROM encounters").get().data);
  assert.equal(stored.iv, null);
  assert.equal(stored.cp, null);
  assert.equal(stored.level, null);
});

test("encounter is marked caught when the same spawn is caught, either order", async () => {
  const f = fixture();
  const u = await (await f.regV2()).json();
  await f.send(u.secret, [f.enc]);
  await f.send(u.secret, [{...f.cat, eid: "0000000000000007", encounter_id: "12345"}]);
  let row = JSON.parse(f.raw.prepare("SELECT data FROM encounters").get().data);
  assert.equal(row.caught, true);
  assert.equal(f.raw.prepare("SELECT count(*) n FROM catches").get().n, 1);
  const map = await (await f.call("/v1/admin/map", "GET", undefined, f.env.ADMIN_SECRET)).json();
  assert.equal(map.encounters.length, 1);
  assert.equal(map.encounters[0].caught, true);
  assert.equal(map.catches.length, 1);
  assert.equal(map.stats.recent_encounters, 1);
  // Catch first, encounter later: the encounter is stored already marked.
  const u2 = await (await f.regV2()).json();
  await f.send(u2.secret, [{...f.cat, eid: "0000000000000008", encounter_id: "999"}]);
  await f.send(u2.secret, [{...f.enc, eid: "0000000000000009", encounter_id: "999"}]);
  row = JSON.parse(f.raw.prepare("SELECT data FROM encounters WHERE install_id=?").get(u2.id).data);
  assert.equal(row.caught, true);
});

test("encounter does not move the position marker and respects position consent", async () => {
  const f = fixture();
  const noPos = await (await f.regV2(false, true, true)).json();
  await f.send(noPos.secret, [f.enc]);
  assert.equal(f.raw.prepare("SELECT lat FROM installs WHERE id=?").get(noPos.id).lat, null);
  const me = await (await f.call("/v1/me", "GET", undefined, noPos.secret)).json();
  assert.equal(me.encounters.length, 1);
  assert.equal(me.encounters[0].lat, undefined);
  assert.equal(me.encounters[0].lon, undefined);
  const withPos = await (await f.regV2(true, true, true)).json();
  await f.send(withPos.secret, [{...f.enc, eid: "000000000000000a"}]);
  assert.equal(f.raw.prepare("SELECT lat FROM installs WHERE id=?").get(withPos.id).lat, null);
  const me2 = await (await f.call("/v1/me", "GET", undefined, withPos.secret)).json();
  assert.equal(me2.encounters[0].lat, 10);
});

test("encounters scope revocation deletes history without touching other scopes", async () => {
  const f = fixture();
  const u = await (await f.regV2()).json();
  await f.send(u.secret, [f.pos, f.cat, f.enc]);
  assert.equal((await f.call("/v1/me/encounters", "DELETE", undefined, u.secret)).status, 200);
  const me = await (await f.call("/v1/me", "GET", undefined, u.secret)).json();
  assert.equal(me.consent.encounters, false);
  assert.equal(me.consent.position, true);
  assert.equal(me.consent.catches, true);
  assert.equal(me.encounters.length, 0);
  assert.equal(me.catches.length, 1);
  assert.equal(me.position.lat, 10);
  assert.equal((await (await f.send(u.secret, [{...f.enc, eid: "000000000000000b"}])).json()).accepted, 0);
  // Position revocation strips spawn coordinates from encounters, keeping the record.
  const u2 = await (await f.regV2()).json();
  await f.send(u2.secret, [{...f.enc, eid: "000000000000000c"}]);
  assert.equal((await f.call("/v1/me/position", "DELETE", undefined, u2.secret)).status, 200);
  const row = JSON.parse(f.raw.prepare("SELECT data FROM encounters WHERE install_id=?").get(u2.id).data);
  assert.equal(row.lat, undefined);
  assert.equal(row.lon, undefined);
  assert.equal(row.dex, 25);
});

test("migration 0004 applies to a v1 database and keeps encounters off", async () => {
  const raw = new DatabaseSync(":memory:");
  raw.exec("PRAGMA foreign_keys=ON");
  raw.exec(readFileSync(new URL("./migrations/0001.sql", import.meta.url), "utf8"));
  raw.exec(readFileSync(new URL("./migrations/0003.sql", import.meta.url), "utf8"));
  raw.prepare("INSERT INTO installs(id,secret_hash,alias,share_position,share_catches,last_seen) VALUES(?,?,?,?,?,?)")
    .run("id-1", "h".repeat(64), "PGS-00000001", 1, 1, Math.floor(Date.now() / 1000));
  raw.exec(readFileSync(new URL("./migrations/0004.sql", import.meta.url), "utf8"));
  const row = raw.prepare("SELECT share_encounters,consent_version FROM installs").get();
  assert.equal(row.share_encounters, 0);
  assert.equal(row.consent_version, 1);
  assert.equal(raw.prepare("SELECT count(*) n FROM encounters").get().n, 0);
});

test("cleanup removes expired encounters", async () => {
  const f = fixture();
  const u = await (await f.regV2()).json();
  await f.send(u.secret, [f.enc]);
  await cleanup(f.DB, f.now + 8 * 86400);
  assert.equal(f.raw.prepare("SELECT count(*) n FROM encounters").get().n, 0);
});

test("v2 registration accepts encounters as its only scope and rejects bad versions", async () => {
  const f = fixture();
  assert.equal((await f.regV2(false, false, true)).status, 201);
  const none = await f.call("/v1/register", "POST", {app_version: "0.3.10", build: "nonroot", consent: {version: 2, position: false, catches: false, encounters: false}}, null, {"x-pgs-enrollment": f.env.ENROLLMENT_SECRET});
  assert.equal(none.status, 400);
  const badVersion = await f.call("/v1/register", "POST", {app_version: "0.3.10", build: "nonroot", consent: {version: 3, position: true, catches: true, encounters: true}}, null, {"x-pgs-enrollment": f.env.ENROLLMENT_SECRET});
  assert.equal(badVersion.status, 400);
});

test("operator session invalidates delayed responses and cancels old requests", async () => {
  const {createAdminRequestGate, adminPanelHtml}=await import("./admin-panel.mjs");
  const gate=createAdminRequestGate(), pending=gate.snapshot();
  assert.equal(gate.valid(pending),true);
  gate.reset();
  assert.equal(pending.signal.aborted,true);
  assert.equal(gate.valid(pending),false);
  const current=gate.snapshot();
  assert.equal(gate.valid(current),true);
  assert.equal(current.signal.aborted,false);
  const html=adminPanelHtml();
  assert.ok(html.includes("requestGate.reset()"));
  assert.ok(html.includes("if (!requestGate.valid(request)) return;"));
  assert.ok(html.includes('selectPoint(t("selectHint"), null, null)'));
});
