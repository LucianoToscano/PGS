// PGS independent LiveShare protocol v1 batch, consent v2. No outgoing requests or telemetry.
// Consent v2 adds the encounters scope (wild/incense/lure encounters, explicit opt-in,
// off by default). The /v1/events batch envelope stays v:1; /healthz stays protocol:1.
import {ADMIN_CSP, adminPanelHtml} from "./admin-panel.mjs";
const INTERVAL = 15, POSITION_TTL = 120, CATCH_TTL = 7 * 86400, ENCOUNTER_TTL = CATCH_TTL, IDLE_TTL = 30 * 86400;
const TYPES = new Set(["wild","raid","rocket","max","incense","lure","egg","photobomb","other"]);
const ENCOUNTER_KINDS = new Set(["wild","incense","lure"]);
const ENCOUNTER_SOURCES = new Set(["wild","shiny-scan","vgp","shundo"]);
const ACTIVITIES = new Set(["auto-raid","rocket","tour","snipe","route","other","teleport","walk","idle"]);
const nowS = () => Math.floor(Date.now()/1000);
const json = (body,status=200,extra={}) => new Response(JSON.stringify(body),{status,headers:{"Content-Type":"application/json; charset=utf-8","Cache-Control":"no-store","X-Content-Type-Options":"nosniff",...extra}});
const fail = (status,error,extra) => json({error},status,extra);
const isObject = x => !!x && typeof x==="object" && !Array.isArray(x);
const keys = (x,allowed) => isObject(x) && Object.keys(x).every(k=>allowed.includes(k));
const int = (x,min,max) => Number.isInteger(x)&&x>=min&&x<=max;
const finite = (x,min,max) => typeof x==="number"&&Number.isFinite(x)&&x>=min&&x<=max;
const coords = e => finite(e.lat,-90,90)&&finite(e.lon,-180,180)&&!(e.lat===0&&e.lon===0);
const rounded = x => Math.round(x*1e6)/1e6;
const q = (db,sql,...args) => db.prepare(sql).bind(...args);
const digest = async s => Array.from(new Uint8Array(await crypto.subtle.digest("SHA-256",new TextEncoder().encode(s))),b=>b.toString(16).padStart(2,"0")).join("");
const newSecret = () => Array.from(crypto.getRandomValues(new Uint8Array(32)),b=>b.toString(16).padStart(2,"0")).join("");
async function matches(a,b) {
  if (typeof a!=="string"||typeof b!=="string"||b.length<32||a.length>256) return false;
  const x=await digest(a),y=await digest(b); let delta=0;
  for(let i=0;i<x.length;i++)delta|=x.charCodeAt(i)^y.charCodeAt(i);
  return delta===0;
}
async function readBody(req) {
  if(!/^application\/json(?:;|$)/i.test(req.headers.get("content-type")||"")) throw 415;
  const reader=req.body?.getReader(); if(!reader) throw 400;
  let size=0;const parts=[];
  try {
    while(true){const {done,value}=await reader.read();if(done)break;size+=value.length;if(size>65536){await reader.cancel();throw 413;}parts.push(value);}
    const bytes=new Uint8Array(size);let i=0;for(const part of parts){bytes.set(part,i);i+=part.length;}
    const value=JSON.parse(new TextDecoder("utf-8",{fatal:true}).decode(bytes));if(!isObject(value))throw 400;return value;
  } catch(e){throw typeof e==="number"?e:400;} finally{reader.releaseLock();}
}
function event(raw,user,now) {
  if(!isObject(raw)||typeof raw.eid!=="string"||!/^[a-f0-9]{16}$/.test(raw.eid)||!int(raw.ts,now-CATCH_TTL,now+30))return null;
  const common=["eid","type","ts"], e={eid:raw.eid,type:raw.type,ts:Math.min(raw.ts,now)};
  if(raw.type==="bye"&&keys(raw,common))return e;
  const hasLocation = "lat" in raw || "lon" in raw;
  if (hasLocation && !coords(raw)) return null;
  if (user.share_position === 1 && hasLocation) {
    e.lat = rounded(raw.lat);
    e.lon = rounded(raw.lon);
  }
  if(raw.type==="pos"&&hasLocation&&user.share_position===1&&raw.ts>=now-POSITION_TTL&&keys(raw,[...common,"lat","lon","activity"])&&ACTIVITIES.has(raw.activity)){
    e.activity=raw.activity;return e;
  }
  if(raw.type==="catch"&&user.share_catches===1&&keys(raw,[...common,"lat","lon","dex","form","costume","shiny","iv","cp","level","kind","encounter_id"])&&int(raw.dex,1,1025)&&int(raw.form,0,65535)&&int(raw.costume,0,65535)&&typeof raw.shiny==="boolean"&&Array.isArray(raw.iv)&&raw.iv.length===3&&raw.iv.every(x=>int(x,0,15))&&int(raw.cp,10,10000)&&finite(raw.level,1,55)&&Number.isInteger(raw.level*2)&&TYPES.has(raw.kind)&&(raw.encounter_id===undefined||(typeof raw.encounter_id==="string"&&/^[0-9]{1,20}$/.test(raw.encounter_id)))){
    return {...e,dex:raw.dex,form:raw.form,costume:raw.costume,shiny:raw.shiny,iv:raw.iv,cp:raw.cp,level:raw.level,kind:raw.kind,encounter_id:raw.encounter_id??null};
  }
  // An encounter is a spawn the player has seen, not a capture: same identity fields as a
  // catch, but IV/CP/level are only known when the game exposed them, and the kind is
  // restricted to wild/incense/lure. The encounter_id (game encounter id) correlates the
  // encounter with a later catch of the same spawn; it is never the event eid.
  const nullableIv = raw.iv===null||raw.iv===undefined||(Array.isArray(raw.iv)&&raw.iv.length===3&&raw.iv.every(x=>int(x,0,15)));
  const nullableCp = raw.cp===null||raw.cp===undefined||int(raw.cp,10,10000);
  const nullableLevel = raw.level===null||raw.level===undefined||(finite(raw.level,1,55)&&Number.isInteger(raw.level*2));
  if(raw.type==="encounter"&&user.share_encounters===1&&keys(raw,[...common,"lat","lon","dex","form","costume","shiny","iv","cp","level","kind","source","encounter_id"])&&int(raw.dex,1,1025)&&int(raw.form,0,65535)&&int(raw.costume,0,65535)&&typeof raw.shiny==="boolean"&&nullableIv&&nullableCp&&nullableLevel&&ENCOUNTER_KINDS.has(raw.kind)&&ENCOUNTER_SOURCES.has(raw.source)&&(raw.encounter_id===undefined||(typeof raw.encounter_id==="string"&&/^[0-9]{1,20}$/.test(raw.encounter_id)))){
    return {...e,dex:raw.dex,form:raw.form,costume:raw.costume,shiny:raw.shiny,iv:raw.iv??null,cp:raw.cp??null,level:raw.level??null,kind:raw.kind,source:raw.source,encounter_id:raw.encounter_id??null};
  }
  return null;
}
async function authenticate(req,db){
  const token=(req.headers.get("authorization")||"").match(/^Bearer ([a-f0-9]{64})$/)?.[1];
  if(!token)return null;
  return q(db,"SELECT id,secret_hash,alias,share_position,share_catches,share_encounters,consent_version FROM installs WHERE secret_hash=?",await digest(token)).first();
}
const limited=async (binding,key)=>!binding||!(await binding.limit({key})).success;
async function invite(req,env,now) {
  if (env.LIVE_ENABLED !== "true") return fail(503,"sharing_disabled");
  const bearer = (req.headers.get("authorization") || "").match(/^Bearer (.+)$/);
  if (!bearer || !await matches(bearer[1],env.ADMIN_SECRET)) return fail(401,"unauthorized");
  if (await limited(env.REGISTER_LIMIT,"issue-invite")) return fail(429,"rate_limit");
  const code = newSecret();
  const expiresAt = now + 600;
  await q(env.DB,"INSERT INTO enrollment_invites(code_hash,expires_at) VALUES(?,?)",await digest(code),expiresAt).run();
  return json({code,expires_at:expiresAt},201);
}
async function register(req,env,now){
  if(env.LIVE_ENABLED!=="true")return fail(503,"sharing_disabled");
  const code = req.headers.get("x-pgs-invite");
  const adminEnrollment = req.headers.get("x-pgs-enrollment");
  // Self-enrollment is a separate operator-controlled rollout, closed by default.
  // Never accept malformed privileged credentials as anonymous registration.
  const selfEnroll = code === null && adminEnrollment === null && env.SELF_ENROLLMENT_ENABLED === "true";
  if (code ? !/^[0-9a-f]{64}$/.test(code) : !selfEnroll && !await matches(adminEnrollment,env.ENROLLMENT_SECRET)) return fail(403,"enrollment_required");
  // Cloudflare's rate limiter uses the address transiently; no IP is persisted by this Worker.
  if(await limited(env.REGISTER_LIMIT,req.headers.get("cf-connecting-ip")||"unknown"))return fail(429,"rate_limit",{"Retry-After":"60"});
  const b=await readBody(req);
  if(selfEnroll && await limited(env.REGISTER_LIMIT,"self-enroll-global"))return fail(429,"rate_limit",{"Retry-After":"60"});
  if(!keys(b,["app_version","build","consent"]))return fail(400,"explicit_consent_required");
  const c=b.consent;
  const v2=isObject(c)&&c.version===2&&keys(c,["version","position","catches","encounters"]);
  const v1=isObject(c)&&c.version===1&&keys(c,["version","position","catches"]);
  // Consent v1 stays valid and never implies encounters. Encounters need explicit v2 consent.
  if(!(v1||v2)||typeof c.position!=="boolean"||typeof c.catches!=="boolean"||(v2&&typeof c.encounters!=="boolean")||!(c.position||c.catches||(v2&&c.encounters)))return fail(400,"explicit_consent_required");
  const id=crypto.randomUUID(),secret=newSecret(),alias="PGS-"+id.slice(0,8);
  const args = [id,await digest(secret),alias,+c.position,+c.catches,+(v2&&c.encounters),v2?2:1,now];
  const insert = "INSERT INTO installs(id,secret_hash,alias,share_position,share_catches,share_encounters,consent_version,last_seen)";
  if (code) {
    const hash = await digest(code);
    const result = await env.DB.batch([
      q(env.DB,insert+" SELECT ?,?,?,?,?,?,?,? FROM enrollment_invites WHERE code_hash=? AND expires_at>?",...args,hash,now),
      q(env.DB,"DELETE FROM enrollment_invites WHERE code_hash=?",hash)
    ]);
    if (!result[0].meta.changes) return fail(403,"expired_or_used_invite");
  } else if (selfEnroll) {
    const cap = Number(env.SELF_ENROLLMENT_MAX);
    if (!int(cap,1,64)) return fail(503,"self_enrollment_unconfigured");
    // One atomic statement, including the capacity check; no race between reads and insertions.
    const result = await q(env.DB,insert+" SELECT ?,?,?,?,?,?,?,? WHERE (SELECT count(*) FROM installs) < ?",...args,cap).run();
    if (!result.meta.changes) return fail(503,"enrollment_capacity");
  } else {
    await q(env.DB,insert+" VALUES(?,?,?,?,?,?,?,?)",...args).run();
  }
  return json({id,secret,display_name:alias,interval_s:INTERVAL},201);
}
async function events(req,env,user,now){
  if(env.LIVE_ENABLED!=="true")return fail(503,"sharing_disabled");
  const b=await readBody(req);
  if(!keys(b,["v","sent_at","app_version","events"])||b.v!==1||!Array.isArray(b.events)||b.events.length>100||!b.events.length)return fail(400,"invalid_batch");
  const valid=b.events.map(e=>event(e,user,now)).filter(Boolean);
  const catches=valid.filter(e=>e.type==="catch");
  const encounters=valid.filter(e=>e.type==="encounter");
  // Newest marker only; a bye wins ties, preventing delayed position replay after revocation.
  // Only pos/bye are markers: an encounter carries spawn coordinates, never the live marker.
  const marker=valid.filter(e=>e.type==="pos"||e.type==="bye").sort((a,b)=>b.ts-a.ts||(b.type==="bye")-(a.type==="bye"))[0];
  const statements=[q(env.DB,"UPDATE installs SET last_seen=? WHERE id=? AND secret_hash=?",now,user.id,user.secret_hash)];
  if(catches.length)statements.push(q(env.DB,"INSERT OR IGNORE INTO catches(install_id,eid,ts,data) SELECT i.id,json_extract(j.value,'$.eid'),json_extract(j.value,'$.ts'),CASE WHEN i.share_position=1 THEN j.value ELSE json_remove(j.value,'$.lat','$.lon') END FROM installs i,json_each(?) j WHERE i.id=? AND i.secret_hash=? AND i.share_catches=1",JSON.stringify(catches),user.id,user.secret_hash));
  if(encounters.length)statements.push(q(env.DB,"INSERT OR IGNORE INTO encounters(install_id,eid,ts,data) SELECT i.id,json_extract(j.value,'$.eid'),json_extract(j.value,'$.ts'),CASE WHEN i.share_position=1 THEN j.value ELSE json_remove(j.value,'$.lat','$.lon') END FROM installs i,json_each(?) j WHERE i.id=? AND i.secret_hash=? AND i.share_encounters=1",JSON.stringify(encounters),user.id,user.secret_hash));
  // When an encounter becomes a catch, mark the encounter instead of duplicating it on the map.
  // Runs for either side of the pair, so catch-first/encounter-later orders are covered too.
  if(catches.length||encounters.length)statements.push(q(env.DB,"UPDATE encounters SET data=json_set(data,'$.caught',json('true')) WHERE install_id=? AND json_extract(data,'$.encounter_id') IS NOT NULL AND json_extract(data,'$.encounter_id') IN (SELECT json_extract(data,'$.encounter_id') FROM catches WHERE install_id=? AND json_extract(data,'$.encounter_id') IS NOT NULL)",user.id,user.id));
  if(marker){
    if(marker.type==="bye")statements.push(q(env.DB,"UPDATE installs SET marker_ts=?,lat=NULL,lon=NULL,activity=NULL WHERE id=? AND secret_hash=? AND marker_ts<=?",marker.ts,user.id,user.secret_hash,marker.ts));
    else statements.push(q(env.DB,"UPDATE installs SET marker_ts=?,lat=?,lon=?,activity=? WHERE id=? AND secret_hash=? AND share_position=1 AND marker_ts<?",marker.ts,marker.lat,marker.lon,marker.activity,user.id,user.secret_hash,marker.ts));
  }
  await env.DB.batch(statements);
  return json({accept:true,interval_s:INTERVAL,accepted:valid.length,rejected:b.events.length-valid.length},202);
}
async function me(req,env,user,now){
  if(req.method==="DELETE"){
    // D1 foreign-key cascade removes all catches and encounters atomically.
    await q(env.DB,"DELETE FROM installs WHERE id=? AND secret_hash=?",user.id,user.secret_hash).run();
    return json({deleted:true});
  }
  if(req.method==="PATCH"){
    const b=await readBody(req);
    if(!keys(b,["name"])||!(b.name===null||(typeof b.name==="string"&&/^[\p{L}\p{N} _.-]{1,24}$/u.test(b.name))))return fail(400,"invalid_alias");
    const name=b.name||"PGS-"+user.id.slice(0,8);
    const result=await q(env.DB,"UPDATE installs SET alias=?,last_seen=? WHERE id=? AND secret_hash=?",name,now,user.id,user.secret_hash).run();
    return result.meta.changes?json({display_name:name}):fail(401,"unknown_installation");
  }
  if(req.method==="GET"){
    const marker=await q(env.DB,"SELECT lat,lon,activity,marker_ts AS ts FROM installs WHERE id=? AND secret_hash=? AND lat IS NOT NULL AND marker_ts>?",user.id,user.secret_hash,now-POSITION_TTL).first();
    const catches=await q(env.DB,"SELECT data FROM catches WHERE install_id=? AND ts>? ORDER BY ts DESC LIMIT 100",user.id,now-CATCH_TTL).all();
    const encounters=await q(env.DB,"SELECT data FROM encounters WHERE install_id=? AND ts>? ORDER BY ts DESC LIMIT 100",user.id,now-ENCOUNTER_TTL).all();
    return json({display_name:user.alias,consent:{version:user.consent_version||1,position:user.share_position===1,catches:user.share_catches===1,encounters:user.share_encounters===1},position:marker||null,catches:catches.results.map(r=>JSON.parse(r.data)),encounters:encounters.results.map(r=>JSON.parse(r.data))});
  }
  return fail(405,"method_not_allowed");
}
// Scope revocation is monotonic: enabling a scope again requires a new consented registration.
// Re-check current scopes in SQL, not merely the authentication snapshot.
async function revokeScope(env,user,scope,now){
  const db=env.DB;
  const auth=[user.id,user.secret_hash];
  const position=scope==="position";
  const encounters=scope==="encounters";
  const change=position
    ? "UPDATE installs SET share_position=0,lat=NULL,lon=NULL,activity=NULL,last_seen=? WHERE id=? AND secret_hash=?"
    : encounters
    ? "UPDATE installs SET share_encounters=0,last_seen=? WHERE id=? AND secret_hash=?"
    : "UPDATE installs SET share_catches=0,last_seen=? WHERE id=? AND secret_hash=?";
  // Position revocation also strips spawn coordinates from encounters: they are position data.
  const purges=position
    ? [q(db,"UPDATE catches SET data=json_remove(data,'$.lat','$.lon') WHERE install_id IN (SELECT id FROM installs WHERE id=? AND secret_hash=?)",...auth),
       q(db,"UPDATE encounters SET data=json_remove(data,'$.lat','$.lon') WHERE install_id IN (SELECT id FROM installs WHERE id=? AND secret_hash=?)",...auth)]
    : encounters
    ? [q(db,"DELETE FROM encounters WHERE install_id IN (SELECT id FROM installs WHERE id=? AND secret_hash=?)",...auth)]
    : [q(db,"DELETE FROM catches WHERE install_id IN (SELECT id FROM installs WHERE id=? AND secret_hash=?)",...auth)];
  const result=await db.batch([q(db,change,now,...auth),...purges]);
  return result[0].meta.changes?json({revoked:scope}):fail(401,"unknown_installation");
}
async function admin(req,env,now){
  const bearer=(req.headers.get("authorization")||"").match(/^Bearer (.+)$/);
  if(!bearer||!await matches(bearer[1],env.ADMIN_SECRET))return fail(401,"unauthorized");
  if(await limited(env.EVENT_LIMIT,"admin"))return fail(429,"rate_limit",{"Retry-After":"60"});
  const positions=await q(env.DB,"SELECT alias,lat,lon,activity,marker_ts AS ts FROM installs WHERE share_position=1 AND lat IS NOT NULL AND marker_ts>? ORDER BY marker_ts DESC LIMIT 500",now-POSITION_TTL).all();
  const catches=await q(env.DB,"SELECT i.alias,c.data FROM catches c JOIN installs i ON i.id=c.install_id WHERE i.share_catches=1 AND c.ts>? ORDER BY c.ts DESC LIMIT 500",now-CATCH_TTL).all();
  const encounters=await q(env.DB,"SELECT i.alias,e.data FROM encounters e JOIN installs i ON i.id=e.install_id WHERE i.share_encounters=1 AND e.ts>? ORDER BY e.ts DESC LIMIT 500",now-ENCOUNTER_TTL).all();
  const total=await q(env.DB,"SELECT count(*) AS n FROM installs").first();
  const items=catches.results.map(r=>({...JSON.parse(r.data),alias:r.alias}));
  const encounterItems=encounters.results.map(r=>({...JSON.parse(r.data),alias:r.alias}));
  return json({
    positions:positions.results,
    catches:items,
    encounters:encounterItems,
    stats:{installs_total:Number(total?.n||0),active_positions:positions.results.length,recent_catches:items.length,recent_encounters:encounterItems.length,live_enabled:env.LIVE_ENABLED==="true"},
    as_of:now,
    limit:500
  });
}
function adminPanel(){
  return new Response(adminPanelHtml(),{status:200,headers:{
    "Content-Type":"text/html; charset=utf-8",
    "Cache-Control":"no-store",
    "X-Content-Type-Options":"nosniff",
    "Referrer-Policy":"no-referrer",
    "X-Frame-Options":"DENY",
    "Content-Security-Policy":ADMIN_CSP
  }});
}
export async function cleanup(db,now=nowS()){
  await db.batch([
    q(db,"DELETE FROM enrollment_invites WHERE expires_at<=?",now),
    q(db,"DELETE FROM catches WHERE ts<=?",now-CATCH_TTL),
    q(db,"DELETE FROM encounters WHERE ts<=?",now-ENCOUNTER_TTL),
    q(db,"UPDATE installs SET lat=NULL,lon=NULL,activity=NULL WHERE lat IS NOT NULL AND marker_ts<=?",now-POSITION_TTL),
    q(db,"DELETE FROM installs WHERE last_seen<=?",now-IDLE_TTL)
  ]);
}
export default {
  async fetch(req,env){
    try{
      const path=new URL(req.url).pathname,now=nowS();
      if(path==="/healthz"&&req.method==="GET")return json({ok:true,protocol:1});
      if(path==="/admin")return req.method==="GET"?adminPanel():fail(405,"method_not_allowed");
      if(path==="/v1/admin/invites"&&req.method==="POST")return await invite(req,env,now);
      if(path==="/v1/register"&&req.method==="POST")return await register(req,env,now);
      if(path==="/v1/admin/map"&&req.method==="GET")return await admin(req,env,now);
      const scope=path==="/v1/me/position"?"position":path==="/v1/me/catches"?"catches":path==="/v1/me/encounters"?"encounters":null;
      if(path!=="/v1/events"&&path!=="/v1/me"&&!scope)return fail(404,"not_found");
      const user=await authenticate(req,env.DB);
      if(!user)return fail(401,"unknown_installation");
      // Deletion and scope revocation remain available even when sharing is disabled or rate limited.
      if(scope)return req.method==="DELETE"?await revokeScope(env,user,scope,now):fail(405,"method_not_allowed");
      if(!(path==="/v1/me"&&req.method==="DELETE")&&await limited(env.EVENT_LIMIT,user.secret_hash))return fail(429,"rate_limit",{"Retry-After":"60"});
      if(path==="/v1/events")return req.method==="POST"?await events(req,env,user,now):fail(405,"method_not_allowed");
      return await me(req,env,user,now);
    }catch(e){return typeof e==="number"?fail(e,"invalid_request"):fail(503,"service_unavailable");}
  },
  async scheduled(_controller,env,ctx){ctx.waitUntil(cleanup(env.DB));}
};
