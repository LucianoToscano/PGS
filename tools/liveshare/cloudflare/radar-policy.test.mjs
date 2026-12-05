import {test} from 'node:test';
import assert from 'node:assert/strict';
import {normalizeRadar,mergeRadar} from './radar-policy.mjs';
const now=1800000000, options={now,approvedSources:new Set(['authorized','second'])};
const spawn={kind:'spawn',id:'s1',source:'authorized',observedAt:now-10,expiresAt:now+180,lat:35,lon:139,dex:25,iv:[15,15,15],precision:'encounter'};
const raid={kind:'raid',id:'r1',source:'authorized',observedAt:now-10,expiresAt:now+180,lat:35,lon:139,gymId:'gym1',phase:'boss',startsAt:now-100,tier:5,bossDex:386};
test('validated spawn retains source and known IVs',()=>{assert.deepEqual(normalizeRadar(spawn,options).iv,[15,15,15]);assert.equal(normalizeRadar({...spawn,iv:undefined},options).iv,null);});
test('private telemetry and unknown providers are excluded',()=>{for(const x of [{...spawn,kind:'catch'},{...spawn,shiny:true},{...spawn,account:'private'},{...spawn,source:'unknown'}])assert.equal(normalizeRadar(x,options),null);});
test('expiration, coordinates and timestamp units fail closed',()=>{for(const x of [{...spawn,expiresAt:now+59},{...spawn,expiresAt:(now+180)*1000},{...spawn,lat:91},{...spawn,lat:0,lon:0}])assert.equal(normalizeRadar(x,options),null);});
test('raid eggs and active bosses are separate; gym ID and end time required',()=>{assert.equal(normalizeRadar(raid,options).bossDex,386);assert.equal(normalizeRadar({...raid,phase:'egg',startsAt:now+30,bossDex:null},options).bossDex,null);for(const x of [{...raid,gymId:undefined},{...raid,phase:'egg'},{...raid,phase:'egg',bossDex:null},{...raid,startsAt:now+1},{...raid,expiresAt:undefined}])assert.equal(normalizeRadar(x,options),null);});
test('dedupe only within same source and stable id',()=>{const merged=mergeRadar([spawn,{...spawn,observedAt:now,iv:[14,15,15]},{...spawn,source:'second'}],options);assert.equal(merged.length,2);assert.deepEqual(merged.find(x=>x.source==='authorized').iv,[14,15,15]);});
test('quest, rocket and power_spot layers validate provenance, window and type-specific attributes',()=>{
  const questPokemon={kind:'quest',id:'q1',source:'authorized',observedAt:now-20,expiresAt:now+3600,lat:-23.55052,lon:-46.633308,stopId:'stop_1',rewardType:'pokemon',rewardDex:443,task:'Catch 5 Dragon-type'};
  const questItem={kind:'quest',id:'q2',source:'authorized',observedAt:now-20,expiresAt:now+3600,lat:-23.55052,lon:-46.633308,stopId:'stop_2',rewardType:'item',itemId:1301,amount:2};
  assert.equal(normalizeRadar(questPokemon,options).rewardDex,443);
  assert.equal(normalizeRadar(questItem,options).itemId,1301);
  assert.equal(normalizeRadar({...questPokemon,rewardDex:undefined},options),null);
  assert.equal(normalizeRadar({...questItem,amount:0},options),null);

  const rocket={kind:'rocket',id:'rk1',source:'authorized',observedAt:now-15,expiresAt:now+1200,lat:35.6895,lon:139.6917,stopId:'stop_9',category:'leader',characterId:'cliff',lineupDex:[66,142,248]};
  assert.deepEqual(normalizeRadar(rocket,options).lineupDex,[66,142,248]);
  assert.equal(normalizeRadar({...rocket,category:'unknown'},options),null);
  assert.equal(normalizeRadar({...rocket,lineupDex:[1,2,3,4]},options),null);

  const activeMax={kind:'power_spot',id:'ps1',source:'authorized',observedAt:now-30,expiresAt:now+2*86400,lat:51.5074,lon:-0.1278,spotId:'station_7',phase:'active',startsAt:now-600,battleLevel:6,bossDex:6};
  const upcomingMax={kind:'power_spot',id:'ps2',source:'authorized',observedAt:now-30,expiresAt:now+2*86400,lat:51.5074,lon:-0.1278,spotId:'station_8',phase:'upcoming',startsAt:now+900,battleLevel:3};
  assert.equal(normalizeRadar(activeMax,options).gmax,true);
  assert.equal(normalizeRadar(upcomingMax,options).bossDex,null);
  assert.equal(normalizeRadar({...activeMax,bossDex:null},options),null);
  assert.equal(normalizeRadar({...upcomingMax,bossDex:6},options),null);
});

test('local records must not normalize sparse IV or lineup arrays into undefined values',()=>{
  const rocket={...spawn,kind:'rocket',id:'rk2',stopId:'stop_9',category:'leader',characterId:'cliff'};
  delete rocket.dex; delete rocket.iv; delete rocket.precision;
  for (const iv of [Array(3),[15,,15],[15,undefined,15],[15,null,15]]) {
    assert.equal(normalizeRadar({...spawn,iv},options),null);
    assert.deepEqual(mergeRadar([{...spawn,iv}],options),[]);
  }
  for (const lineupDex of [Array(1),[1,,3],[1,undefined],[1,null]]) {
    assert.equal(normalizeRadar({...rocket,lineupDex},options),null);
  }
  assert.deepEqual(normalizeRadar({...spawn,iv:[0,15,0]},options).iv,[0,15,0]);
  assert.deepEqual(normalizeRadar({...rocket,lineupDex:[1]},options).lineupDex,[1]);
  assert.equal(normalizeRadar({...rocket,lineupDex:null},options).lineupDex,null);
});
test('normalization and merge preserve provenance, expiry boundaries and independent kinds',()=>{
  const later={...spawn,observedAt:now,expiresAt:now+60};
  const earlier={...spawn,observedAt:now-20,expiresAt:now+120};
  const sameIdRaid={...raid,id:spawn.id};
  assert.deepEqual(mergeRadar([later,earlier,{...earlier,source:'second'},sameIdRaid],options).map(x=>[x.source,x.kind,x.observedAt,x.expiresAt]),[
    ['authorized','spawn',now,now+60],['second','spawn',now-20,now+120],['authorized','raid',now-10,now+180]
  ]);
  assert.deepEqual(mergeRadar([later],{...options,now:now+1}),[]);
});
