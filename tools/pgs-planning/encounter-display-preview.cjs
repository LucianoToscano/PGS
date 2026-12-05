"use strict";
// Offline display-only prototype for Central #19-23. Input must be explicitly supplied by an authorized caller.
// No discovery, network, device, location lookup, background checks, capture, or session control.
// A radius filters previously supplied display rows only; it does not change scanner coverage.
function encounterDisplay(input) {
  if (!input || typeof input.scope !== "string" || !input.scope.trim() || typeof input.session !== "string" || !input.session.trim() || !Number.isFinite(input.nowMs)) throw new TypeError("explicit scope, session and time required");
  const {scope,session,nowMs}=input;
  const settings=input.settings??{};
  function panelConfig(mode) {
    const raw=settings[mode]??{};
    const radius=raw.displayRadiusMeters??null;
    if (radius!==null && (!Number.isFinite(radius)||radius<0)) throw new RangeError("invalid display radius");
    return {visible:raw.visible===true,displayRadiusMeters:radius};
  }
  const shiny=panelConfig("shiny"),shundo=panelConfig("shundo");
  const unique=new Map(),conflicts=new Set();
  for(const row of Array.isArray(input.rows)?input.rows:[]){
    if(!row||row.scope!==scope||row.session!==session||typeof row.id!=="string"||!row.id.trim()||row.shiny!==true||!Number.isSafeInteger(row.species)||row.species<=0||!Number.isFinite(row.observedMs)||row.observedMs>nowMs||!Number.isFinite(row.expiresMs)||row.expiresMs<=nowMs||row.expiresMs<=row.observedMs)continue;
    const iv=Array.isArray(row.iv)&&row.iv.length===3&&row.iv.every(n=>Number.isInteger(n)&&n>=0&&n<=15)?row.iv.slice():null;
    const distance=Number.isFinite(row.distanceMeters)&&row.distanceMeters>=0?row.distanceMeters:null;
    const item={id:row.id,species:row.species,iv,distanceMeters:distance,observedMs:row.observedMs,expiresMs:row.expiresMs};
    if(unique.has(row.id)&&JSON.stringify(unique.get(row.id))!==JSON.stringify(item))conflicts.add(row.id);
    else if(!unique.has(row.id))unique.set(row.id,item);
  }
  const rows=[...unique.values()].filter(row=>!conflicts.has(row.id)).sort((a,b)=>b.observedMs-a.observedMs||(a.id<b.id?-1:a.id>b.id?1:0));
  function build(config,perfect){
    const matching=rows.filter(row=>(!perfect||row.iv?.every(n=>n===15))&&(config.displayRadiusMeters===null||(row.distanceMeters!==null&&row.distanceMeters<=config.displayRadiusMeters)));
    return {...config,matchedCount:matching.length,rows:config.visible?matching.map(row=>({...row,iv:row.iv?.slice()??null})):[]};
  }
  return {shiny:build(shiny,false),shundo:build(shundo,true),conflictCount:conflicts.size};
}
function selfTest() {
 const row={scope:"fixture-a",session:"s1",id:"a",species:1,shiny:true,iv:[15,15,15],distanceMeters:80,observedMs:100,expiresMs:200};
 const make=(rows,settings={shiny:{visible:true},shundo:{visible:true}})=>encounterDisplay({scope:"fixture-a",session:"s1",nowMs:150,rows,settings});
 function eq(actual,expected){if(JSON.stringify(actual)!==JSON.stringify(expected))throw new Error(JSON.stringify({actual,expected}));}
 eq(make([row,row]).shiny.matchedCount,1);
 eq(make([row,{...row,id:"b",iv:[15,14,15],observedMs:120}]).shundo.matchedCount,1);
 eq(make([row,{...row,id:"b",iv:null,observedMs:120}]).shiny.rows.map(r=>r.id),["b","a"]);
 eq(make([row,{...row,id:"b",scope:"other"},{...row,id:"c",session:"old"},{...row,id:"d",expiresMs:150},{...row,id:"e",shiny:false}]).shiny.matchedCount,1);
 eq(make([row],{shiny:{visible:false},shundo:{visible:true}}).shiny.rows,[]);
 eq(make([row],{shiny:{visible:false},shundo:{visible:true}}).shundo.rows.length,1);
 eq(make([row],{shiny:{visible:true,displayRadiusMeters:80},shundo:{visible:true,displayRadiusMeters:79}}).shiny.matchedCount,1);
 eq(make([row],{shiny:{visible:true,displayRadiusMeters:80},shundo:{visible:true,displayRadiusMeters:79}}).shundo.matchedCount,0);
 eq(make([{...row,distanceMeters:null}],{shiny:{visible:true,displayRadiusMeters:80},shundo:{visible:true}}).shiny.matchedCount,0);
 eq(make([{...row,distanceMeters:null}],{shiny:{visible:true,displayRadiusMeters:80},shundo:{visible:true}}).shundo.matchedCount,1);
 eq(make([row,{...row,iv:[1,1,1]}]).conflictCount,1);
 eq(make([row,{...row,iv:[1,1,1]}]).shiny.rows,[]);
 let rejected=false;try{make([row],{shiny:{displayRadiusMeters:-1}});}catch(e){rejected=e instanceof RangeError;}eq(rejected,true);
 eq(make([row],{}).shiny.visible,false);
 return 14;
}
module.exports={encounterDisplay,selfTest};
if(require.main===module)console.log(selfTest()+" synthetic checks passed");
