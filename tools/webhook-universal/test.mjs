import { normalizeWebhookBatch } from "./normalize.mjs";
function runTests(normalize) {
  const now = 1_800_000_000_000;
  const source = {id:"synthetic-fixture",enabled:true,authorized:true,format:"rocketmap-v1",allowedTypes:["pokemon","raid"]};
  const p = {type:"pokemon",message:{encounter_id:"fixture-1",pokemon_id:25,latitude:0,longitude:0,last_modified_time:now-1000,disappear_time:now/1000+60,individual_attack:15,individual_defense:0,individual_stamina:"",verified:true,trainer_name:"do-not-copy"}};
  const raid = {type:"raid",message:{gym_id:"fixture-gym",latitude:0,longitude:0,start:now/1000+10,end:now/1000+120,level:5,pokemon_id:null}};
  let count = 0;
  function assert(condition, label) { if (!condition) throw Error(label); count++; }
  function reject(raw, cfg=source) { let rejected=false;try{normalize(raw,cfg,now)}catch{rejected=true}assert(rejected,"expected rejection"); }
  const json = (v)=>JSON.stringify(v);
  const out=normalize(json([p,p,raid]),source,now);
  assert(out.length===2,"duplicate");
  assert(out[0].data.iv.defense===0 && out[0].data.iv.stamina===null,"unknown vs zero");
  assert(out[0].expiresAt===now+60000 && out[0].observedAt===now-1000,"timestamp units");
  assert(out[0].location.accuracy==="unknown" && out[0].data.tthVerified===true,"TTH not coordinate confidence");
  assert(!json(out).includes("do-not-copy"),"allowlist fields");
  assert(out[1].data.pokemonId===null && out[1].observationClock==="received","raid egg");
  assert(normalize(json([p,{...p,message:{...p.message,individual_stamina:15}}]),source,now).length===2,"preserve changed observation");
  assert(normalize("[]",source,now).length===0,"empty batch");
  reject(json([p]),{...source,enabled:false});
  reject(json([p]),{...source,authorized:false});
  reject(json([p]),{...source,allowedTypes:["raid"]});
  reject(json([{...p,message:{...p.message,latitude:91}}]));
  reject(json([{...p,message:{...p.message,individual_attack:16}}]));
  reject(json([{...p,message:{...p.message,disappear_time:now/1000}}]));
  reject(json([{...p,message:{...p.message,last_modified_time:now+61000}}]));
  reject(json([{type:"unrecognized",message:{}}]));
  reject(json([{...p,message:{...p.message,encounter_id:123}}]));
  reject(json([{...raid,message:{...raid.message,end:raid.message.start}}]));
  reject("{bad");
  reject(" ".repeat(65537));
  reject(json(Array(101).fill(p)));
  return count;
}
console.log("Offline contract assertions passed:", runTests(normalizeWebhookBatch));
