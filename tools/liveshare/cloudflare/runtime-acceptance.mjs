// One-shot runtime acceptance on an isolated synthetic-only D1 database.
import worker,{cleanup} from "./worker.mjs";
const secret=()=>Array.from(crypto.getRandomValues(new Uint8Array(32)),v=>v.toString(16).padStart(2,"0")).join("");
const reply=(data,status=200)=>new Response(JSON.stringify(data),{status,headers:{"Content-Type":"application/json","Cache-Control":"no-store"}});
async function acceptance(env){
  const db=env.DB,checks=[],admin=secret(),enrollment=secret();
  const runEnv={...env,LIVE_ENABLED:"true",ADMIN_SECRET:admin,ENROLLMENT_SECRET:enrollment};
  const call=async (path,method="GET",body=null,bearer=null,extra={})=>{
    const headers={"content-type":"application/json",...extra};
    if(bearer)headers.authorization="Bearer "+bearer;
    const res=await worker.fetch(new Request("https://runtime.test"+path,{method,headers,...(body===null?{}:{body:JSON.stringify(body)})}),runEnv);
    return {status:res.status,body:await res.json(),cache:res.headers.get("cache-control")};
  };
  function expect(name,ok){if(!ok)throw Error(name);checks.push(name);}
  const scalar=async(sql,...args)=>await db.prepare(sql).bind(...args).first();
  const n=Math.floor(Date.now()/1000);
  const pos={eid:"0000000000000001",type:"pos",ts:n,lat:10,lon:20,activity:"idle"};
  const cat={eid:"0000000000000002",type:"catch",ts:n,lat:10,lon:20,dex:25,form:0,costume:0,shiny:false,iv:[15,15,15],cp:500,level:20,kind:"wild"};
  const enc={eid:"0000000000000006",type:"encounter",ts:n,lat:10,lon:20,kind:"wild"};
  const send=(token,events)=>call("/v1/events","POST",{v:1,events},token);
  let failed=null;
  try{
    expect("closed-without-admin",(await call("/v1/admin/invites","POST")).status===401);
    const invite=await call("/v1/admin/invites","POST",null,admin);
    expect("admin-invite",invite.status===201&&invite.body.expires_at>n&&/^[a-f0-9]{64}$/.test(invite.body.code));
    const makeReg=(code,position,catches,ip,encounters=false)=>call("/v1/register","POST",{consent:{version:1,position,catches,encounters}},null,{"x-pgs-invite":code,"cf-connecting-ip":ip});
    const a=await makeReg(invite.body.code,true,true,"192.0.2.1",true);
    expect("register-with-explicit-consent",a.status===201&&a.body.secret?.length===64);
    const u=a.body;
    expect("single-use-invite",(await makeReg(invite.body.code,true,true,"192.0.2.1")).status===403);
    expect("hashed-install-secret",(await scalar("SELECT secret_hash FROM installs WHERE id=?",u.id)).secret_hash!==u.secret);
    const inviteB=await call("/v1/admin/invites","POST",null,admin);
    expect("second-invite",inviteB.status===201);
    const b=await makeReg(inviteB.body.code,false,true,"192.0.2.2");
    expect("catches-only-registration",b.status===201);
    const v=b.body;
    const posted=await send(u.secret,[pos,cat,{...cat,eid:"0000000000000003",trainer:"synthetic"}]);
    expect("event-validation",posted.status===202&&posted.body.accepted===2&&posted.body.rejected===1);
    await send(u.secret,[cat]);
    expect("deduplication",(await scalar("SELECT count(*) AS n FROM catches WHERE install_id=?",u.id)).n===1);
    const encPosted=await send(u.secret,[enc]);
    expect("encounter-consent-and-dedup",encPosted.body.accepted===1&&(await send(u.secret,[enc])).body.accepted===1&&(await scalar("SELECT count(*) AS n FROM encounters WHERE install_id=?",u.id)).n===1);
    await send(u.secret,[{...enc,eid:"0000000000000007"}]);
    await send(u.secret,[{...cat,eid:"0000000000000007"}]);
    expect("encounter-to-catch-transition",(await scalar("SELECT count(*) AS n FROM encounters WHERE install_id=?",u.id)).n===1&&(await scalar("SELECT count(*) AS n FROM catches WHERE install_id=?",u.id)).n===2);
    const postedB=await send(v.secret,[pos,cat]);
    expect("scope-enforcement",postedB.body.accepted===1&&postedB.body.rejected===1);
    const bv=await call("/v1/me","GET",null,v.secret);
    expect("private-history-and-no-location",bv.status===200&&bv.body.position===null&&bv.body.catches.length===1&&bv.body.catches[0].lat===undefined&&bv.body.catches[0].lon===undefined);
    const map=await call("/v1/admin/map","GET",null,admin);
    expect("authenticated-map",map.status===200&&map.body.positions.length===1&&map.body.catches.length===3&&map.body.encounters.length===1&&map.body.stats.recent_encounters===1&&map.cache==="no-store");
    expect("no-public-map",(await call("/v1/public/map")).status===404);
    // Position is revoked first, while an encounter is still stored, so the
    // gate verifies that revoking position also deletes the encounters.
    const revokeP=await call("/v1/me/position","DELETE",null,u.secret);
    const av=await call("/v1/me","GET",null,u.secret);
    expect("revoke-position",revokeP.status===200&&av.body.position===null&&av.body.consent.position===false&&av.body.consent.encounters===false&&av.body.encounters.length===0&&av.body.catches[0].lat===undefined);
    const revokeE=await call("/v1/me/encounters","DELETE",null,u.secret);
    expect("revoke-encounters",revokeE.status===200&&(await scalar("SELECT count(*) AS n FROM encounters WHERE install_id=?",u.id)).n===0&&(await send(u.secret,[enc])).body.accepted===0);
    const after=await send(u.secret,[pos,{...cat,eid:"0000000000000004"}]);
    expect("revoked-position-not-restored",after.body.accepted===1&&(await scalar("SELECT count(*) AS n FROM catches WHERE install_id=? AND json_extract(data,'$.lat') IS NOT NULL",u.id)).n===0);
    const revokeC=await call("/v1/me/catches","DELETE",null,u.secret);
    expect("revoke-catches-and-isolation",revokeC.status===200&&(await scalar("SELECT count(*) AS n FROM catches WHERE install_id=?",u.id)).n===0&&(await scalar("SELECT count(*) AS n FROM catches WHERE install_id=?",v.id)).n===1);
    expect("revoked-catches-not-restored",(await send(u.secret,[{...cat,eid:"0000000000000005"}])).body.accepted===0);
    const before=await call("/v1/me","GET",null,v.secret);
    expect("remaining-installation-private",before.body.catches.length===1);
    // Test real expiration cleanup on synthetic history using an advanced clock.
    await cleanup(db,n+7*86400+1);
    expect("retention-cleanup",(await scalar("SELECT count(*) AS n FROM catches")).n===0);
    expect("delete-installation",(await call("/v1/me","DELETE",null,u.secret)).status===200&&(await call("/v1/me","GET",null,u.secret)).status===401);
    expect("delete-second-installation",(await call("/v1/me","DELETE",null,v.secret)).status===200);
    const key="synthetic-rate-"+secret();
    let limited=false;for(let i=0;i<12;i++){if(!(await env.REGISTER_LIMIT.limit({key})).success){limited=true;break;}}
    expect("runtime-rate-limiter",limited);
  }catch(e){failed=typeof e?.message==="string"&&/^[a-z0-9-]+$/.test(e.message)?e.message:"runtime-exception";}
  finally{
    await db.batch([db.prepare("DELETE FROM installs"),db.prepare("DELETE FROM catches"),db.prepare("DELETE FROM enrollment_invites")]);
  }
  const empty=await scalar("SELECT (SELECT count(*) FROM installs) AS installs,(SELECT count(*) FROM catches) AS catches,(SELECT count(*) FROM enrollment_invites) AS invites");
  const ok=failed===null&&empty.installs===0&&empty.catches===0&&empty.invites===0;
  return {ok,checks,failed,empty};
}
export default {async fetch(req,env){
  if(req.method!=="GET"||new URL(req.url).pathname!=="/selftest")return reply({error:"not_found"},404);
  const gate=await env.DB.prepare("UPDATE runtime_test_gate SET state='running' WHERE id=1 AND state='ready' RETURNING id").first();
  if(!gate){
    const prior=await env.DB.prepare("SELECT state,result FROM runtime_test_gate WHERE id=1").first();
    return prior?.state==="done"?reply(JSON.parse(prior.result)):reply({error:"already_running"},409);
  }
  let result;
  try{result=await acceptance(env)}catch{result={ok:false,failed:"harness-error"}}
  await env.DB.prepare("UPDATE runtime_test_gate SET state='done',result=? WHERE id=1").bind(JSON.stringify(result)).run();
  return reply(result,result.ok?200:500);
}};
